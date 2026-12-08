// std::jthread and std::stop_token for every platform. On Android (NDK libc++ at API 29) they are not available
// in the form the game uses, so a small equivalent is built here. Elsewhere the standard types are used as they are.
#pragma once

#if defined(__ANDROID__)

#include <atomic>
#include <memory>
#include <thread>
#include <type_traits>
#include <utility>

namespace pvz {

class stop_token {
 public:
  stop_token() = default;
  explicit stop_token(std::shared_ptr<std::atomic<bool>> flag) : flag_(std::move(flag)) {}
  bool stop_requested() const noexcept { return flag_ && flag_->load(std::memory_order_acquire); }

 private:
  std::shared_ptr<std::atomic<bool>> flag_;
};

// Same contract as std::jthread: the destructor requests a stop and joins; a callable that takes a stop_token
// receives one, and one that takes no arguments is called as it is.
class jthread {
 public:
  jthread() noexcept = default;

  template <class F, class = std::enable_if_t<!std::is_same_v<std::decay_t<F>, jthread>>>
  explicit jthread(F&& f) : stop_(std::make_shared<std::atomic<bool>>(false)) {
    stop_token token(stop_);
    thread_ = std::thread([fn = std::forward<F>(f), token]() mutable {
      if constexpr (std::is_invocable_v<decltype(fn)&, stop_token>) fn(token);
      else fn();
    });
  }

  jthread(jthread&& other) noexcept = default;
  jthread& operator=(jthread&& other) noexcept {
    if (this != &other) {
      request_stop();
      if (thread_.joinable()) thread_.join();
      thread_ = std::move(other.thread_);
      stop_ = std::move(other.stop_);
    }
    return *this;
  }
  jthread(const jthread&) = delete;
  jthread& operator=(const jthread&) = delete;

  ~jthread() {
    request_stop();
    if (thread_.joinable()) thread_.join();
  }

  bool joinable() const noexcept { return thread_.joinable(); }
  void join() { thread_.join(); }
  void detach() { thread_.detach(); }
  void request_stop() noexcept {
    if (stop_) stop_->store(true, std::memory_order_release);
  }
  stop_token get_stop_token() const noexcept { return stop_token(stop_); }

 private:
  std::thread thread_;
  std::shared_ptr<std::atomic<bool>> stop_;
};

}  // namespace pvz

#else

namespace pvz {
using jthread = std::jthread;
using stop_token = std::stop_token;
}  // namespace pvz

#endif
