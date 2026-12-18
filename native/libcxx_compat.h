// Ferrari-Chic: lo que el port de PC usa de C++20/23 y la libc++ del NDK aún no trae
// (en PC se compila con libstdc++). Se incluye en todo el código C++ (-include) y cada
// bloque solo se activa si la comprobación de CMakeLists.txt vio que faltaba.
#pragma once
// Solo para el código C++20 o posterior (las bibliotecas de terceros en C++11/17 no lo necesitan).
#if defined(__cplusplus) && __cplusplus >= 202002L

#include <chrono>
#include <cstdlib>
#include <cstring>

// ---- std::chrono::clock_cast / clock_time_conversion (C++20) -------------------------
#if FERRARI_NEED_CLOCK_CAST
namespace std::chrono {
template <class Dest, class Source>
struct clock_time_conversion {};

template <class Clock>
struct clock_time_conversion<Clock, Clock> {
  template <class Duration>
  time_point<Clock, Duration> operator()(const time_point<Clock, Duration>& t) const { return t; }
};

template <class Dest, class Source, class Duration>
auto clock_cast(const time_point<Source, Duration>& t) {
  return clock_time_conversion<Dest, Source>{}(t);
}
}  // namespace std::chrono
#endif

// ---- std::jthread / std::stop_token (C++20) ----------------------------------------
#if FERRARI_NEED_JTHREAD
#include <atomic>
#include <functional>
#include <memory>
#include <mutex>
#include <thread>
#include <type_traits>
#include <utility>
#include <vector>
namespace std {
namespace ferrari_detail {
struct stop_state {
  std::atomic<bool> requested{false};
  std::mutex mutex;
  std::vector<std::pair<unsigned long long, std::function<void()>>> callbacks;
  unsigned long long next_id = 1;
};
}  // namespace ferrari_detail

class stop_token {
 public:
  stop_token() noexcept = default;
  bool stop_requested() const noexcept { return state_ && state_->requested.load(); }
  bool stop_possible() const noexcept { return state_ != nullptr; }

 private:
  explicit stop_token(std::shared_ptr<ferrari_detail::stop_state> s) : state_(std::move(s)) {}
  std::shared_ptr<ferrari_detail::stop_state> state_;
  friend class stop_source;
  template <class> friend class stop_callback;
};

class stop_source {
 public:
  stop_source() : state_(std::make_shared<ferrari_detail::stop_state>()) {}
  stop_token get_token() const noexcept { return stop_token(state_); }
  bool stop_requested() const noexcept { return state_ && state_->requested.load(); }
  bool request_stop() noexcept {
    if (!state_ || state_->requested.exchange(true)) return false;
    std::vector<std::pair<unsigned long long, std::function<void()>>> run;
    {
      std::lock_guard<std::mutex> lock(state_->mutex);
      run.swap(state_->callbacks);
    }
    for (auto& c : run) c.second();
    return true;
  }

 private:
  std::shared_ptr<ferrari_detail::stop_state> state_;
};

template <class Callback>
class stop_callback {
 public:
  template <class C>
  explicit stop_callback(const stop_token& token, C&& cb) : state_(token.state_), cb_(std::forward<C>(cb)) {
    if (!state_) return;
    if (state_->requested.load()) { cb_(); state_.reset(); return; }
    std::lock_guard<std::mutex> lock(state_->mutex);
    if (state_->requested.load()) {
      state_.reset();
    } else {
      id_ = state_->next_id++;
      state_->callbacks.emplace_back(id_, [this] { cb_(); });
      return;
    }
    cb_();
  }
  ~stop_callback() {
    if (!state_) return;
    std::lock_guard<std::mutex> lock(state_->mutex);
    auto& v = state_->callbacks;
    for (auto it = v.begin(); it != v.end(); ++it) if (it->first == id_) { v.erase(it); break; }
  }
  stop_callback(const stop_callback&) = delete;
  stop_callback& operator=(const stop_callback&) = delete;

 private:
  std::shared_ptr<ferrari_detail::stop_state> state_;
  Callback cb_;
  unsigned long long id_ = 0;
};
template <class C> stop_callback(stop_token, C) -> stop_callback<C>;

class jthread {
 public:
  using id = std::thread::id;
  jthread() noexcept : source_() {}
  template <class F, class... Args, class = std::enable_if_t<!std::is_same_v<std::decay_t<F>, jthread>>>
  explicit jthread(F&& f, Args&&... args) : source_() {
    if constexpr (std::is_invocable_v<std::decay_t<F>, stop_token, std::decay_t<Args>...>) {
      thread_ = std::thread(std::forward<F>(f), source_.get_token(), std::forward<Args>(args)...);
    } else {
      thread_ = std::thread(std::forward<F>(f), std::forward<Args>(args)...);
    }
  }
  jthread(jthread&& o) noexcept : source_(std::move(o.source_)), thread_(std::move(o.thread_)) {}
  jthread& operator=(jthread&& o) noexcept {
    if (this != &o) {
      stop_and_join();
      source_ = std::move(o.source_);
      thread_ = std::move(o.thread_);
    }
    return *this;
  }
  ~jthread() { stop_and_join(); }
  bool joinable() const noexcept { return thread_.joinable(); }
  void join() { thread_.join(); }
  void detach() { thread_.detach(); }
  id get_id() const noexcept { return thread_.get_id(); }
  std::thread::native_handle_type native_handle() { return thread_.native_handle(); }
  stop_source get_stop_source() noexcept { return source_; }
  stop_token get_stop_token() const noexcept { return source_.get_token(); }
  bool request_stop() noexcept { return source_.request_stop(); }
  static unsigned hardware_concurrency() noexcept { return std::thread::hardware_concurrency(); }

 private:
  void stop_and_join() {
    if (thread_.joinable()) {
      source_.request_stop();
      thread_.join();
    }
  }
  stop_source source_;
  std::thread thread_;
};
}  // namespace std
#endif

// ---- std::from_chars para float/double (C++17, libc++ < 20) ------------------------
#if FERRARI_NEED_FROM_CHARS_FLOAT
#include <cerrno>
#include <charconv>
#include <string>
#include <system_error>
namespace std {
namespace ferrari_detail {
template <class T>
inline from_chars_result from_chars_float(const char* first, const char* last, T& value, chars_format fmt) {
  std::string text(first, last);
  if (fmt == chars_format::hex && !(text.size() > 1 && text[0] == '0' && (text[1] == 'x' || text[1] == 'X')))
    text.insert(0, "0x");
  const char* begin = text.c_str();
  char* end = nullptr;
  errno = 0;
  const long double parsed = std::strtold(begin, &end);
  if (end == begin) return {first, errc::invalid_argument};
  size_t used = size_t(end - begin);
  if (fmt == chars_format::hex) used = used >= 2 ? used - 2 : 0;
  if (errno == ERANGE) return {first + used, errc::result_out_of_range};
  value = static_cast<T>(parsed);
  return {first + used, errc()};
}
}  // namespace ferrari_detail
inline from_chars_result from_chars(const char* first, const char* last, float& value,
                                    chars_format fmt = chars_format::general) {
  return ferrari_detail::from_chars_float(first, last, value, fmt);
}
inline from_chars_result from_chars(const char* first, const char* last, double& value,
                                    chars_format fmt = chars_format::general) {
  return ferrari_detail::from_chars_float(first, last, value, fmt);
}
}  // namespace std
#endif

#endif  // C++20
