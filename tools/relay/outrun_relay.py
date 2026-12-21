#!/usr/bin/env python3
"""Servidor relay UDP para OutRun Online Arcade (Ferrari-Chic / ReXGlue).

Implementa el protocolo PDRH/PDRW/PDRD/PDRE esperado por xam_netplay.cpp
en el puerto UDP 30760 por defecto, sin dependencias externas.

Uso en un servidor/VPS Linux:
    python3 tools/relay/outrun_relay.py --host 0.0.0.0 --port 30760

Protecciones (un relay abierto en internet):
  - Cada cliente se identifica por su token (8 bytes al azar por sesión) y por la
    dirección desde la que se registró: los datos que llegan con ese token desde
    otra dirección se descartan. El cliente repite PDRH cada 2 s, y es PDRH quien
    actualiza la dirección (cambio de red o de puerto NAT).
  - Límite de paquetes por IP de origen (cubeta de fichas) y de difusiones por
    cliente: una difusión se reenvía a toda la sala, así que es lo que más
    multiplica el tráfico.
  - Límite de clientes por IP, por sala y en total; tamaños máximos de paquete.
  - Las respuestas de error (más largas que la petición) también van limitadas,
    para que el servidor no sirva de amplificador con direcciones falsas.
  - Salas: "public" es la de todos; cualquier otro nombre es una sala aparte que
    solo encuentra quien lo conoce (úsalo como clave de una partida privada).
"""

from __future__ import annotations

import argparse
import dataclasses
import logging
import socket
import struct
import time

MAGIC_HELLO = b"PDRH"
MAGIC_WELCOME = b"PDRW"
MAGIC_DATA = b"PDRD"
MAGIC_ERROR = b"PDRE"
PROTOCOL_VERSION = 1
CLIENT_TIMEOUT_S = 20.0
MAX_ROOM_CLIENTS = 64
MAX_CLIENTS_PER_IP = 8
MAX_CLIENTS_TOTAL = 2000
HELLO_SIZE = 52
MAX_DATA_SIZE = 1500           # cabecera PDRD (20) + carga útil de XNet (< 1300 bytes)
# Cubetas de fichas: (paquetes por segundo, ráfaga).
IP_RATE = (1500.0, 3000.0)     # todo lo que llega desde una IP (varios jugadores tras un NAT)
BROADCAST_RATE = (25.0, 60.0)  # difusiones de un cliente (búsqueda de partidas, QoS)
ERROR_RATE = (2.0, 5.0)        # respuestas PDRE hacia una IP
IP_BUCKET_IDLE_S = 60.0


class Bucket:
    """Cubeta de fichas: take() es False cuando se ha agotado."""

    __slots__ = ("rate", "burst", "tokens", "stamp")

    def __init__(self, rate: float, burst: float, now: float) -> None:
        self.rate = rate
        self.burst = burst
        self.tokens = burst
        self.stamp = now

    def take(self, now: float, cost: float = 1.0) -> bool:
        self.tokens = min(self.burst, self.tokens + (now - self.stamp) * self.rate)
        self.stamp = now
        if self.tokens < cost:
            return False
        self.tokens -= cost
        return True


@dataclasses.dataclass
class Client:
    token: bytes
    addr: tuple[str, int]
    room: str
    name: str
    vip: bytes
    last_seen: float
    broadcasts: Bucket


@dataclasses.dataclass
class Source:
    packets: Bucket
    errors: Bucket
    last_seen: float
    dropped: int = 0


def clean_text(raw: bytes, default: str) -> str:
    text = raw.split(b"\x00", 1)[0].decode("utf-8", "replace").strip()
    text = "".join(ch for ch in text if ch.isprintable())
    return text[:16] or default


class RelayServer:
    def __init__(self, host: str, port: int) -> None:
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self.sock.bind((host, port))
        self.sock.settimeout(1.0)
        self.by_token: dict[bytes, Client] = {}
        self.rooms: dict[str, dict[bytes, Client]] = {}
        self.sources: dict[str, Source] = {}
        self.clients_per_ip: dict[str, int] = {}

    # --- límites ---------------------------------------------------------------
    def _source(self, ip: str, now: float) -> Source:
        src = self.sources.get(ip)
        if src is None:
            src = Source(Bucket(*IP_RATE, now), Bucket(*ERROR_RATE, now), now)
            self.sources[ip] = src
        src.last_seen = now
        return src

    def _send_error(self, addr: tuple[str, int], msg: str, now: float) -> None:
        if not self._source(addr[0], now).errors.take(now):
            return
        payload = MAGIC_ERROR + b"\x00" + msg.encode("utf-8", "replace")[:200]
        self._send(payload, addr)

    def _send(self, payload: bytes, addr: tuple[str, int]) -> None:
        try:
            self.sock.sendto(payload, addr)
        except OSError as e:  # (una dirección que ya no existe, una red caída)
            logging.debug("sendto %s:%d: %s", addr[0], addr[1], e)

    # --- salas -----------------------------------------------------------------
    def _alloc_vip(self, room: str, token: bytes, req_vip: bytes) -> bytes | None:
        peers = self.rooms.setdefault(room, {})
        existing = self.by_token.get(token)
        if existing and existing.room == room:
            return existing.vip
        if req_vip[:2] == b"\x0a\x4d" and req_vip[3] not in (0, 255):
            if req_vip not in peers:
                return req_vip
        for host_id in range(2, 254):
            cand = bytes((10, 77, 1, host_id))
            if cand not in peers:
                return cand
        return None

    def _remove_client(self, client: Client) -> None:
        self.by_token.pop(client.token, None)
        ip = client.addr[0]
        left = self.clients_per_ip.get(ip, 1) - 1
        if left > 0:
            self.clients_per_ip[ip] = left
        else:
            self.clients_per_ip.pop(ip, None)
        peers = self.rooms.get(client.room)
        if peers is not None:
            peers.pop(client.vip, None)
            if not peers:
                self.rooms.pop(client.room, None)

    def _move_ip(self, client: Client, addr: tuple[str, int]) -> bool:
        """El cliente aparece en otra IP (cambio de red): cuenta en la nueva."""
        old_ip, new_ip = client.addr[0], addr[0]
        if old_ip == new_ip:
            client.addr = addr
            return True
        if self.clients_per_ip.get(new_ip, 0) >= MAX_CLIENTS_PER_IP:
            return False
        left = self.clients_per_ip.get(old_ip, 1) - 1
        if left > 0:
            self.clients_per_ip[old_ip] = left
        else:
            self.clients_per_ip.pop(old_ip, None)
        self.clients_per_ip[new_ip] = self.clients_per_ip.get(new_ip, 0) + 1
        client.addr = addr
        return True

    # --- mensajes --------------------------------------------------------------
    def _handle_hello(self, data: bytes, addr: tuple[str, int], now: float) -> None:
        if len(data) != HELLO_SIZE or data[4] != PROTOCOL_VERSION:
            return
        token = data[8:16]
        if token == b"\x00" * 8:
            return
        room = clean_text(data[16:32], "public")
        name = clean_text(data[32:48], "Player")
        req_vip = data[48:52]

        old = self.by_token.get(token)
        if old and old.room != room:
            self._remove_client(old)
            old = None

        if old is None:
            if len(self.by_token) >= MAX_CLIENTS_TOTAL:
                self._send_error(addr, "Server is full", now)
                return
            if self.clients_per_ip.get(addr[0], 0) >= MAX_CLIENTS_PER_IP:
                self._send_error(addr, "Too many players from this address", now)
                return
            if len(self.rooms.get(room, {})) >= MAX_ROOM_CLIENTS:
                self._send_error(addr, "Room is full", now)
                return

        vip = self._alloc_vip(room, token, req_vip)
        if vip is None:
            self._send_error(addr, "No virtual IP available", now)
            return

        if old is None:
            client = Client(token=token, addr=addr, room=room, name=name, vip=vip, last_seen=now,
                            broadcasts=Bucket(*BROADCAST_RATE, now))
            self.by_token[token] = client
            self.rooms.setdefault(room, {})[vip] = client
            self.clients_per_ip[addr[0]] = self.clients_per_ip.get(addr[0], 0) + 1
            logging.info("Joined room=%s vip=%s name=%s addr=%s:%d (%d online)",
                         room, socket.inet_ntoa(vip), name, addr[0], addr[1], len(self.by_token))
        else:
            if old.addr != addr and not self._move_ip(old, addr):
                self._send_error(addr, "Too many players from this address", now)
                return
            old.name = name
            old.last_seen = now
            client = old

        welcome = (
            MAGIC_WELCOME
            + b"\x00\x00\x00\x00"
            + token
            + client.vip
            + socket.inet_aton(addr[0])
            + struct.pack("!H", addr[1])
        )
        self._send(welcome, addr)

    def _handle_data(self, data: bytes, addr: tuple[str, int], now: float) -> None:
        if len(data) < 20 or len(data) > MAX_DATA_SIZE:
            return
        token = data[4:12]
        client = self.by_token.get(token)
        # Solo desde la dirección registrada (PDRH la actualiza): un token visto
        # en la red no basta para mandar datos en nombre de otro.
        if client is None or client.addr != addr:
            return
        client.last_seen = now
        src_port, dst_ip, dst_port = struct.unpack("!H4sH", data[12:20])
        out = MAGIC_DATA + client.vip + struct.pack("!HH", src_port, dst_port) + data[20:]
        peers = self.rooms.get(client.room, {})
        is_broadcast = dst_ip == b"\xff\xff\xff\xff" or (dst_ip[:2] == b"\x0a\x4d" and dst_ip[3] == 255)
        if is_broadcast:
            if not client.broadcasts.take(now):
                return
            for peer in peers.values():
                if peer.token != token:
                    self._send(out, peer.addr)
        else:
            target = peers.get(dst_ip)
            if target is not None and target.token != token:
                self._send(out, target.addr)

    def _prune(self, now: float) -> None:
        expired = [c for c in self.by_token.values() if now - c.last_seen > CLIENT_TIMEOUT_S]
        for client in expired:
            logging.info("Expired room=%s vip=%s name=%s",
                         client.room, socket.inet_ntoa(client.vip), client.name)
            self._remove_client(client)
        for ip in [ip for ip, s in self.sources.items() if now - s.last_seen > IP_BUCKET_IDLE_S]:
            src = self.sources.pop(ip)
            if src.dropped:
                logging.warning("Rate limited %s: %d packets dropped", ip, src.dropped)

    def run(self) -> None:
        last_prune = time.monotonic()
        while True:
            try:
                data, addr = self.sock.recvfrom(4096)
            except (TimeoutError, socket.timeout):
                data = b""
                addr = ("", 0)
            except OSError as e:  # (ICMP de un destino inalcanzable en algunos sistemas)
                logging.debug("recvfrom: %s", e)
                continue
            now = time.monotonic()
            if len(data) >= 4:
                src = self._source(addr[0], now)
                if not src.packets.take(now):
                    src.dropped += 1
                    if src.dropped in (1, 1000, 100000):
                        logging.warning("Rate limiting %s (%d packets dropped so far)", addr[0], src.dropped)
                else:
                    magic = data[:4]
                    if magic == MAGIC_HELLO:
                        self._handle_hello(data, addr, now)
                    elif magic == MAGIC_DATA:
                        self._handle_data(data, addr, now)
            if now - last_prune >= 5.0:
                self._prune(now)
                last_prune = now


def main() -> None:
    parser = argparse.ArgumentParser(description="OutRun Online Arcade UDP Relay")
    parser.add_argument("--host", default="0.0.0.0", help="Bind IP (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=30760, help="UDP port (default: 30760)")
    parser.add_argument("--verbose", action="store_true", help="Debug logging")
    args = parser.parse_args()
    logging.basicConfig(level=logging.DEBUG if args.verbose else logging.INFO,
                        format="%(asctime)s %(levelname)s %(message)s")
    logging.info("Relay listening on %s:%d/udp", args.host, args.port)
    RelayServer(args.host, args.port).run()


if __name__ == "__main__":
    main()
