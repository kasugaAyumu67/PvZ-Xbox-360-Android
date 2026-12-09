// PvZ Android (2026-12-09): host model of patch 0013 (src/audio/sdl/sdl_audio_driver.cpp, SDLCallback). A producer
// thread (the game's audio worker, SubmitFrame) and a device thread (the SDL callback) share a queue under one mutex.
// The device side either holds the mutex through the conversion and the device write (the 0.10.0 code) or only while
// it touches the queue (the patched code). The device write is simulated with a sleep, as SDL_PutAudioStreamData may
// block. The test checks that every block arrives once and in order, and reports how long the producer waited for
// the mutex under each rule. Build from the repo root:
//   g++ -std=c++17 -O2 -pthread -o /tmp/acl tests/sdk_patches/test_audio_callback_lock.cpp && /tmp/acl
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <mutex>
#include <algorithm>
#include <queue>
#include <thread>
#include <vector>

using clk = std::chrono::steady_clock;

struct Shared {
  std::mutex lock;
  std::queue<int> queued, unused;
  bool done = false;
};

// The device side of one callback block: the conversion (fast) and the device write (slow, sleeps).
static void DeviceWrite() { std::this_thread::sleep_for(std::chrono::microseconds(1500)); }

// Runs `blocks` blocks through the device side. `hold_lock_through_write` selects the 0.10.0 rule.
// The device pulls one block per 5.33 ms, as the AAudio/SDL clock does: its phase against the producer's is free, so
// the two collide at random, as on the phone.
static void Device(Shared& s, int blocks, bool hold_lock_through_write, std::vector<int>& got) {
  int taken = 0;
  while (taken < blocks) {
    std::this_thread::sleep_for(std::chrono::microseconds(5333));
    std::unique_lock<std::mutex> guard(s.lock);
    if (s.queued.empty()) {
      continue;
    }
    int block = s.queued.front();
    s.queued.pop();
    if (hold_lock_through_write) {
      DeviceWrite();  // 0.10.0: the mutex is held while the device is written
      s.unused.push(block);
      got.push_back(block);
      ++taken;
    } else {
      guard.unlock();
      DeviceWrite();  // patched: the mutex is free while the device is written
      guard.lock();
      s.unused.push(block);
      got.push_back(block);
      ++taken;
    }
  }
}

// The producer (SubmitFrame): one short lock to take a buffer, one to queue it. Records the longest lock wait.
static void Producer(Shared& s, int blocks, double& worst_wait_ms, double& total_wait_ms) {
  for (int i = 0; i < blocks; ++i) {
    // The game's audio worker produces a block about every 5 ms, with jitter.
    static thread_local unsigned seed = 12345u;
    seed = seed * 1103515245u + 12345u;
    std::this_thread::sleep_for(std::chrono::microseconds(4500 + (seed >> 16) % 1500));
    const auto t0 = clk::now();
    {
      std::unique_lock<std::mutex> guard(s.lock);
      const auto waited = std::chrono::duration<double, std::milli>(clk::now() - t0).count();
      worst_wait_ms = std::max(worst_wait_ms, waited);
      total_wait_ms += waited;
      if (!s.unused.empty()) s.unused.pop();
      s.queued.push(i);
    }
  }
}

static bool Run(bool hold, const char* name, double& worst, double& total) {
  Shared s;
  const int blocks = 300;
  std::vector<int> got;
  got.reserve(blocks);
  worst = total = 0;
  std::thread device([&] { Device(s, blocks, hold, got); });
  std::thread producer([&] { Producer(s, blocks, worst, total); });
  producer.join();
  device.join();
  bool ordered = got.size() == size_t(blocks);
  for (size_t i = 0; ordered && i < got.size(); ++i) ordered = got[i] == int(i);
  std::printf("%-22s blocks %d, in order %s, producer longest lock wait %.2f ms, total %.1f ms\n", name, blocks,
              ordered ? "yes" : "NO", worst, total);
  return ordered;
}

int main() {
  double worst_old = 0, total_old = 0, worst_new = 0, total_new = 0;
  bool ok_old = Run(true, "0.10.0 (lock held)", worst_old, total_old);
  bool ok_new = Run(false, "patched (lock free)", worst_new, total_new);
  const bool better = total_new < total_old;
  std::printf("%s\n", ok_old && ok_new && better ? "ALL AUDIO LOCK CHECKS PASSED (0 failures)" : "FAILURES");
  return ok_old && ok_new && better ? 0 : 1;
}
