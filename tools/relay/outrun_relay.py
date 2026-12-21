#!/usr/bin/env python3
"""Servidor relay UDP para OutRun Online Arcade (Ferrari-Chic / ReXGlue).

Implementa el protocolo PDRH/PDRW/PDRD/PDRE esperado por xam_netplay.cpp
en el puerto UDP 30760 por defecto, sin dependencias externas.

Uso en un servidor/VPS Linux:
    python3 tools/relay/outrun_relay.py --host 0.0.0.0 --port 30760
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
MAX_ROOM_CLIENTS = 250


@dataclasses.dataclass
class Client:
    token: bytes
    addr: tuple[str, int]
    room: str
    name: str
    vip: bytes
    last_seen: float


class RelayServer:
    def __init__(self, host: str, port: int) -> None:
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self.sock.bind((host, port))
        self.sock.settimeout(1.0)
        self.by_token: dict[bytes, Client] = {}
        self.rooms: dict[str, dict[bytes, Client]] = {}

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
        for sub in range(2, 254):
            for host_id in range(2, 254):
                cand = bytes((10, 77, sub, host_id))
                if cand not in peers:
                    return cand
        return None

    def _remove_client(self, client: Client) -> None:
        self.by_token.pop(client.token, None)
        peers = self.rooms.get(client.room)
        if peers is not None:
            peers.pop(client.vip, None)
            if not peers:
                self.rooms.pop(client.room, None)

    def _send_error(self, addr: tuple[str, int], msg: str) -> None:
        payload = MAGIC_ERROR + b"\x00" + msg.encode("utf-8", "replace")[:200]
        self.sock.sendto(payload, addr)

    def _handle_hello(self, data: bytes, addr: tuple[str, int], now: float) -> None:
        if len(data) < 52 or data[4] != PROTOCOL_VERSION:
            return
        token = data[8:16]
        room = data[16:32].split(b"\x00", 1)[0].decode("utf-8", "replace").strip() or "public"
        name = data[32:48].split(b"\x00", 1)[0].decode("utf-8", "replace").strip() or "Player"
        req_vip = data[48:52]

        old = self.by_token.get(token)
        if old and old.room != room:
            self._remove_client(old)
            old = None

        if old is None and len(self.rooms.get(room, {})) >= MAX_ROOM_CLIENTS:
            self._send_error(addr, "Room is full")
            return

        vip = self._alloc_vip(room, token, req_vip)
        if vip is None:
            self._send_error(addr, "No virtual IP available")
            return

        if old is None:
            client = Client(token=token, addr=addr, room=room, name=name, vip=vip, last_seen=now)
            self.by_token[token] = client
            self.rooms.setdefault(room, {})[vip] = client
            logging.info("Joined room=%s vip=%s name=%s addr=%s:%d",
                         room, socket.inet_ntoa(vip), name, addr[0], addr[1])
        else:
            old.addr = addr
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
        self.sock.sendto(welcome, addr)

    def _handle_data(self, data: bytes, addr: tuple[str, int], now: float) -> None:
        if len(data) < 20:
            return
        token = data[4:12]
        client = self.by_token.get(token)
        if client is None:
            return
        client.addr = addr
        client.last_seen = now
        src_port, dst_ip, dst_port = struct.unpack("!H4sH", data[12:20])
        out = MAGIC_DATA + client.vip + struct.pack("!HH", src_port, dst_port) + data[20:]
        peers = self.rooms.get(client.room, {})
        is_broadcast = dst_ip == b"\xff\xff\xff\xff" or (dst_ip[:2] == b"\x0a\x4d" and dst_ip[3] == 255)
        if is_broadcast:
            for peer in peers.values():
                if peer.token != token:
                    self.sock.sendto(out, peer.addr)
        else:
            target = peers.get(dst_ip)
            if target is not None and target.token != token:
                self.sock.sendto(out, target.addr)

    def _prune(self, now: float) -> None:
        expired = [c for c in self.by_token.values() if now - c.last_seen > CLIENT_TIMEOUT_S]
        for client in expired:
            logging.info("Expired room=%s vip=%s name=%s",
                         client.room, socket.inet_ntoa(client.vip), client.name)
            self._remove_client(client)

    def run(self) -> None:
        last_prune = time.monotonic()
        while True:
            try:
                data, addr = self.sock.recvfrom(4096)
            except TimeoutError:
                data = b""
                addr = ("", 0)
            now = time.monotonic()
            if len(data) >= 4:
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
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    logging.info("Relay listening on %s:%d/udp", args.host, args.port)
    RelayServer(args.host, args.port).run()


if __name__ == "__main__":
    main()
