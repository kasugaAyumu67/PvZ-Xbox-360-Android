// PvZ Android (2026-12-09): the game's audio goes to AAudio directly, not through SDL's audio stream.
// Adapted from s4ep1-xbla-android-port (app/src/android/s4_aaudio_driver.cpp), with the same design and the same
// pacing rule (audio_pace.h, the ps3recomp clock rule). Log lines start with "[aaudio".
//
// Why: the SDK's SDL driver takes frames_mutex_ in its device callback, and the game's audio worker takes the same mutex
// in SubmitFrame. Every time the game held it, the device callback waited, and that wait is a gap in the sound. This
// driver has one producer (SubmitFrame, the game's audio worker) and one consumer (the AAudio callback), joined by a
// ring of atomic indices, so neither side waits for the other.
//
// Pacing: the permits are released on a monotonic 5.33 ms cadence (PacerLoop), not on the device's pulls. A device that
// pulls two blocks at once turned the game's steady events into pairs; the device queue only guards the drift between
// the two clocks.
//
// If AAudio cannot open or start, the system falls back to the SDL driver the SDK already has. Switch it off with
// pvz_android_aaudio = false.
#include "android/pvz_aaudio_driver.h"

#include "audio_pace.h"

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <thread>

#include <aaudio/AAudio.h>
#include <sys/resource.h>
#include <sys/types.h>
#include <unistd.h>

#include <rex/audio/audio_driver.h>
#include <rex/audio/audio_system.h>
#include <rex/audio/conversion.h>
#include <rex/audio/downmix.h>
#include <rex/audio/flags.h>
#include <rex/audio/sdl/sdl_audio_driver.h>
#include <rex/cvar.h>
#include <rex/logging.h>
#include <rex/runtime.h>
#include <rex/thread.h>

REXCVAR_DEFINE_BOOL(pvz_android_aaudio, true, "Audio",
                    "Android: the game's audio goes to AAudio directly, without SDL's audio stream (see "
                    "pvz_aaudio_driver.cpp). Off = the SDL driver, as before.");
REXCVAR_DEFINE_BOOL(pvz_audio_android_low_latency, false, "Audio",
                    "Android: AAudio low-latency performance mode. Off (default) keeps the device's larger buffer, so a "
                    "short CPU hiccup in the game does not become a gap in the sound.");
REXCVAR_DEFINE_INT32(pvz_audio_android_buffer_bursts, 0, "Audio",
                     "Android: AAudio buffer size in bursts (2 = Google's recommended double buffer); 0 = the device "
                     "default.");
REXCVAR_DEFINE_BOOL(pvz_audio_android_callback_nice, true, "Audio",
                    "Android: the AAudio callback thread at nice -16. Refused without root on some phones; the log says.");
REXCVAR_DEFINE_INT32(pvz_audio_underrun_fade_ms, 5, "Audio",
                     "Android: when the game's audio runs out, the last sample fades to silence over this many ms, and "
                     "the next audio fades in over the same time, so the cut is not a click.");

namespace pvz::audio {

// X_STATUS_SUCCESS and X_STATUS_UNSUCCESSFUL expand to a cast to X_STATUS, which is declared in namespace rex.
using rex::X_STATUS;

namespace {

constexpr uint32_t kSampleRate = 48000;

// The AAudio driver. Its methods are documented where they are defined.
class PvzAAudioDriver final : public rex::audio::AudioDriver {
 public:
  PvzAAudioDriver(rex::memory::Memory* memory, rex::thread::Semaphore* semaphore);
  ~PvzAAudioDriver() override;

  bool Initialize();
  void Shutdown();

  void SubmitFrame(uint32_t frame_ptr) override;

 private:
  static aaudio_data_callback_result_t DataCallback(AAudioStream* stream, void* user_data, void* audio_data,
                                                    int32_t num_frames);
  static void ErrorCallback(AAudioStream* stream, void* user_data, aaudio_result_t error);

  // Device side, on AAudio's own thread only.
  void Pull(float* out, int32_t frames);
  // Clock thread: releases one permit per 5.33 ms cadence step (audio_pace.h).
  void PacerLoop();
  void LogWindow(std::chrono::steady_clock::time_point now);

  bool OpenStream();
  void CloseStream();

  // One game audio frame: 256 sample frames of stereo output = 512 floats.
  static constexpr size_t kChannelSamples = 256;
  static constexpr size_t kOutChannels = 2;
  static constexpr size_t kBlockFloats = kChannelSamples * kOutChannels;
  // Ring of 64 blocks (the SDK's kMaximumQueuedFrames). A power of two, so the index is masked and a block never crosses
  // the end of the ring.
  static constexpr size_t kRingFloats = 64 * kBlockFloats;
  static constexpr size_t kRingMask = kRingFloats - 1;
  static_assert((kRingFloats & (kRingFloats - 1)) == 0, "ring size must be a power of two");

  rex::thread::Semaphore* semaphore_ = nullptr;
  AAudioStream* stream_ = nullptr;
  std::atomic<bool> running_{false};

  std::unique_ptr<float[]> ring_;
  // Producer writes write_, consumer writes read_. Each is monotonic and masked only when indexing.
  alignas(64) std::atomic<size_t> write_{0};
  alignas(64) std::atomic<size_t> read_{0};
  // Permits released by the pacer that the producer has not turned into blocks yet, less one per SubmitFrame.
  std::atomic<int32_t> permits_outstanding_{0};
  // The device's last pull (steady_clock ns, 0 = none yet). The pacer reads it to know whether the device is alive.
  std::atomic<int64_t> last_pull_ns_{0};

  // Consumer-only state.
  float last_sample_[kOutChannels] = {};
  uint32_t silent_frames_ = 0;  // silent sample frames in a row (the fade-out runs over this many)
  uint32_t fade_in_left_ = 0;   // sample frames of the fade-in still to apply
  bool silent_ = true;
  bool priority_tried_ = false;

  // 10 s window for the log line (consumer only).
  struct Window {
    uint64_t callbacks = 0;
    uint64_t silent_frames = 0;
    uint64_t frames = 0;
    int64_t max_gap_us = 0;
    size_t min_queue = SIZE_MAX;
    size_t max_queue = 0;
  };
  Window window_;
  std::chrono::steady_clock::time_point last_callback_{};
  std::chrono::steady_clock::time_point window_start_{};

  std::thread pacer_thread_;

  // AAUDIO_ERROR_DISCONNECTED (headphones, Bluetooth): AAudio does not allow closing or reopening the stream from its own
  // error callback, so the reopen runs on this thread. The ring survives the reopen.
  std::thread reopen_thread_;
  std::atomic<bool> reopening_{false};
  // Control path only (open, close, reopen). The data callback never takes it.
  std::mutex control_;
};

PvzAAudioDriver::PvzAAudioDriver(rex::memory::Memory* memory, rex::thread::Semaphore* semaphore)
    : AudioDriver(memory), semaphore_(semaphore), ring_(new float[kRingFloats]()) {}

PvzAAudioDriver::~PvzAAudioDriver() {
  Shutdown();
}

bool PvzAAudioDriver::OpenStream() {
  AAudioStreamBuilder* builder = nullptr;
  aaudio_result_t result = AAudio_createStreamBuilder(&builder);
  if (result != AAUDIO_OK || !builder) {
    REXLOG_ERROR("[aaudio] AAudio_createStreamBuilder failed: {}", AAudio_convertResultToText(result));
    return false;
  }

  const bool low_latency = REXCVAR_GET(pvz_audio_android_low_latency);
  AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_FLOAT);
  AAudioStreamBuilder_setChannelCount(builder, int32_t(kOutChannels));
  AAudioStreamBuilder_setSampleRate(builder, int32_t(kSampleRate));
  AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
  AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
  AAudioStreamBuilder_setPerformanceMode(
      builder, low_latency ? AAUDIO_PERFORMANCE_MODE_LOW_LATENCY : AAUDIO_PERFORMANCE_MODE_NONE);
  // One data callback per game audio block (256 sample frames), so every callback takes exactly one block from the ring.
  AAudioStreamBuilder_setFramesPerDataCallback(builder, int32_t(kChannelSamples));
  // Games declare their usage: the system then routes and sizes the stream for a game.
  AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_GAME);
  AAudioStreamBuilder_setContentType(builder, AAUDIO_CONTENT_TYPE_MUSIC);
  AAudioStreamBuilder_setDataCallback(builder, DataCallback, this);
  AAudioStreamBuilder_setErrorCallback(builder, ErrorCallback, this);

  result = AAudioStreamBuilder_openStream(builder, &stream_);
  AAudioStreamBuilder_delete(builder);
  if (result != AAUDIO_OK || !stream_) {
    REXLOG_ERROR("[aaudio] AAudioStreamBuilder_openStream failed: {}", AAudio_convertResultToText(result));
    stream_ = nullptr;
    return false;
  }

  const int32_t burst_frames = AAudioStream_getFramesPerBurst(stream_);
  const int32_t buffer_bursts = REXCVAR_GET(pvz_audio_android_buffer_bursts);
  if (buffer_bursts > 0 && burst_frames > 0) {
    const int32_t set = AAudioStream_setBufferSizeInFrames(stream_, buffer_bursts * burst_frames);
    REXLOG_INFO("[aaudio] buffer set to {} bursts of {} frames: result {}", buffer_bursts, burst_frames, set);
  }
  REXLOG_INFO("[aaudio] burst {} frames (one callback is {} frames)", burst_frames, kChannelSamples);

  result = AAudioStream_requestStart(stream_);
  if (result != AAUDIO_OK) {
    REXLOG_ERROR("[aaudio] AAudioStream_requestStart failed: {}", AAudio_convertResultToText(result));
    AAudioStream_close(stream_);
    stream_ = nullptr;
    return false;
  }

  // The rate and channels AAudio actually gave, not the ones asked for. The game's blocks are 48 kHz, 6 channels folded to
  // 2: if the stream runs at another rate, every sound plays at the wrong speed and pitch.
  const int32_t got_rate = AAudioStream_getSampleRate(stream_);
  const int32_t got_channels = AAudioStream_getChannelCount(stream_);
  REXLOG_INFO("[aaudio] stream started: asked {} Hz / {} ch, got {} Hz / {} ch, device buffer {} frames, performance {}",
              kSampleRate, kOutChannels, got_rate, got_channels, AAudioStream_getBufferSizeInFrames(stream_),
              low_latency ? "low latency" : "normal");
  if (got_rate != int32_t(kSampleRate) || got_channels != int32_t(kOutChannels)) {
    REXLOG_WARN("[aaudio] the stream did not open as asked (48000 Hz, 2 ch): if the rate or channels differ, the sound may "
                "play at the wrong speed; check the got values above");
  }
  return true;
}

void PvzAAudioDriver::CloseStream() {
  if (stream_) {
    AAudioStream_requestStop(stream_);
    AAudioStream_close(stream_);
    stream_ = nullptr;
  }
}

bool PvzAAudioDriver::Initialize() {
  // The permits the SDK released before this driver existed (initial_permits(), see RegisterClient). The count starts from
  // the real number, so the pacer's queue estimate is right from the first callback.
  permits_outstanding_.store(int32_t(initial_permits()), std::memory_order_relaxed);
  {
    std::lock_guard<std::mutex> lock(control_);
    if (!OpenStream()) {
      return false;
    }
  }
  window_start_ = std::chrono::steady_clock::now();
  running_.store(true, std::memory_order_release);
  pacer_thread_ = std::thread([this]() { PacerLoop(); });
  REXLOG_INFO("[aaudio] clock pacer on: one permit per 5.33 ms, queue HI {} LO {} blocks", AUDIO_PACE_QUEUE_HI_BLOCKS,
              AUDIO_PACE_QUEUE_LO_BLOCKS);
  return true;
}

void PvzAAudioDriver::Shutdown() {
  if (!running_.exchange(false, std::memory_order_acq_rel)) {
    return;
  }

  // A reopen in progress must end before the stream is closed. It is joined outside the lock, because that thread takes it.
  std::thread pending;
  {
    std::lock_guard<std::mutex> lock(control_);
    pending = std::move(reopen_thread_);
  }
  if (pending.joinable()) {
    pending.join();
  }

  if (pacer_thread_.joinable()) {
    pacer_thread_.join();  // it sees running_ == false within one sleep
  }

  // Wake the game's audio worker if it is waiting for a permit.
  if (semaphore_) {
    semaphore_->Release(16, nullptr);
  }

  std::lock_guard<std::mutex> lock(control_);
  CloseStream();
}

void PvzAAudioDriver::SubmitFrame(uint32_t frame_ptr) {
  // Every call uses one permit, whether or not the block is kept.
  permits_outstanding_.fetch_sub(1, std::memory_order_relaxed);
  if (!running_.load(std::memory_order_acquire)) {
    return;
  }

  float* input = memory_->TranslateVirtual<float*>(frame_ptr);
  if (!input) {
    return;
  }

  // Only the producer writes write_, so a relaxed load is enough. The consumer's read_ is acquired so this side never
  // overwrites a block the device has not taken yet.
  const size_t w = write_.load(std::memory_order_relaxed);
  const size_t r = read_.load(std::memory_order_acquire);
  if (kRingFloats - (w - r) < kBlockFloats) {
    // The ring is full. The pacer keeps the queue below its HI mark, so this should not happen; the block is dropped.
    return;
  }

  // The ring holds whole blocks at multiples of kBlockFloats and its size is a multiple of that, so a block never wraps.
  float* dst = ring_.get() + (w & kRingMask);
  if (REXCVAR_GET(audio_mute)) {
    std::memset(dst, 0, kBlockFloats * sizeof(float));
  } else {
    // Same conversion as the SDL driver: big-endian 6 channels to interleaved stereo, with the SDK's fold and gain.
    rex::audio::conversion::sequential_6_BE_to_interleaved_2_LE(dst, input, kChannelSamples,
                                                                rex::audio::GetStereoFold(),
                                                                rex::audio::GetOutputGain());
  }
  write_.store(w + kBlockFloats, std::memory_order_release);
}

aaudio_data_callback_result_t PvzAAudioDriver::DataCallback(AAudioStream* /*stream*/, void* user_data,
                                                            void* audio_data, int32_t num_frames) {
  auto* self = static_cast<PvzAAudioDriver*>(user_data);
  if (!self || !audio_data || num_frames <= 0) {
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
  }
  self->last_pull_ns_.store(std::chrono::duration_cast<std::chrono::nanoseconds>(
                                std::chrono::steady_clock::now().time_since_epoch())
                                .count(),
                            std::memory_order_release);
  self->Pull(static_cast<float*>(audio_data), num_frames);
  return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void PvzAAudioDriver::Pull(float* out, int32_t frames) {
  if (!priority_tried_) {
    // Once, from this thread: AAudio's callback thread is not the game's audio worker, so the worker's nice -16 does not
    // reach it.
    priority_tried_ = true;
    if (REXCVAR_GET(pvz_audio_android_callback_nice)) {
      const pid_t tid = gettid();
      if (setpriority(PRIO_PROCESS, static_cast<id_t>(tid), -16) == 0) {
        REXLOG_INFO("[aaudio] callback thread tid {} at nice -16", tid);
      } else {
        REXLOG_WARN("[aaudio] callback thread: setpriority(-16) refused for tid {}: errno {}", tid, errno);
      }
    }
  }

  const auto now = std::chrono::steady_clock::now();
  if (last_callback_.time_since_epoch().count() != 0) {
    const int64_t gap_us = std::chrono::duration_cast<std::chrono::microseconds>(now - last_callback_).count();
    window_.max_gap_us = std::max(window_.max_gap_us, gap_us);
  }
  last_callback_ = now;
  ++window_.callbacks;

  const size_t want = size_t(frames) * kOutChannels;
  const size_t r = read_.load(std::memory_order_relaxed);
  const size_t w = write_.load(std::memory_order_acquire);
  // Both counts are even, so n is a whole number of stereo frames.
  const size_t n = std::min(w - r, want);

  if (n > 0) {
    const size_t pos = r & kRingMask;
    const size_t first = std::min(n, kRingFloats - pos);
    std::memcpy(out, ring_.get() + pos, first * sizeof(float));
    if (n > first) {
      std::memcpy(out + first, ring_.get(), (n - first) * sizeof(float));
    }
  }
  // Publish the consumed samples only after they are copied out.
  read_.store(r + n, std::memory_order_release);

  // Underrun fades, per stereo frame: a missing frame fades the last sample out to zero; the first audio after a gap fades
  // in over the same time. Both are a few milliseconds, so the ear hears no step.
  const size_t audio_frames = n / kOutChannels;
  const uint32_t fade = uint32_t(std::max(REXCVAR_GET(pvz_audio_underrun_fade_ms), 0)) * 48u;  // 48 frames per ms
  for (int32_t i = 0; i < frames; ++i) {
    float* frame = out + size_t(i) * kOutChannels;
    if (size_t(i) < audio_frames) {
      if (silent_) {
        silent_ = false;
        silent_frames_ = 0;
        fade_in_left_ = fade;
      }
      if (fade_in_left_ > 0 && fade > 0) {
        const float gain = float(fade - fade_in_left_) / float(fade);
        frame[0] *= gain;
        frame[1] *= gain;
        --fade_in_left_;
      }
      last_sample_[0] = frame[0];
      last_sample_[1] = frame[1];
    } else {
      silent_ = true;
      fade_in_left_ = 0;
      float gain = 0.0f;
      if (silent_frames_ < fade) {
        gain = 1.0f - float(silent_frames_) / float(fade);
        ++silent_frames_;
      }
      frame[0] = last_sample_[0] * gain;
      frame[1] = last_sample_[1] * gain;
      ++window_.silent_frames;
    }
  }
  window_.frames += uint64_t(frames);

  const size_t queued = (w - std::min(w, r + n)) / kBlockFloats;
  window_.min_queue = std::min(window_.min_queue, queued);
  window_.max_queue = std::max(window_.max_queue, queued);

  if (now - window_start_ >= std::chrono::seconds(10)) {
    LogWindow(now);
  }
}

void PvzAAudioDriver::PacerLoop() {
  using Clock = std::chrono::steady_clock;
  const auto to_ns = [](Clock::time_point t) {
    return uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(t.time_since_epoch()).count());
  };
  audio_pace_state state;
  audio_pace_init(&state, to_ns(Clock::now()));
  uint64_t mixes = 0, skips = 0, restarts = 0;
  size_t queue_max = 0;
  auto window_start = Clock::now();

  while (running_.load(std::memory_order_acquire)) {
    const auto now = Clock::now();
    const uint64_t now_ns = to_ns(now);
    // Device alive: the last pull came within 50 ms.
    const int64_t last = last_pull_ns_.load(std::memory_order_acquire);
    const bool has_device = last != 0 && now_ns - uint64_t(last) <= 50'000'000ull;
    // Blocks the device has ahead, plus permits released that the game has not made into blocks yet: a released permit
    // counts as queued at once, so the cadence does not release a burst while the game is still working.
    const size_t w = write_.load(std::memory_order_acquire);
    const size_t r = read_.load(std::memory_order_acquire);
    const uint32_t ring_blocks = uint32_t((w - std::min(w, r)) / kBlockFloats);
    const uint32_t outstanding = uint32_t(std::max(permits_outstanding_.load(std::memory_order_relaxed), 0));
    const uint32_t queued = ring_blocks + outstanding;
    queue_max = std::max(queue_max, size_t(queued));

    const audio_pace_decision decision = audio_pace_decide(&state, now_ns, queued, has_device);
    if (decision.reanchored) {
      ++restarts;
    }
    switch (decision.action) {
      case AUDIO_PACE_ACTION_MIX:
        if (semaphore_->Release(1, nullptr)) {
          permits_outstanding_.fetch_add(1, std::memory_order_relaxed);
          ++mixes;
        } else {
          // The semaphore is full (the queue is at its maximum): do not spin on it.
          std::this_thread::sleep_for(std::chrono::microseconds(500));
        }
        break;
      case AUDIO_PACE_ACTION_SKIP:
        ++skips;
        break;
      case AUDIO_PACE_ACTION_SLEEP:
        std::this_thread::sleep_until(Clock::time_point(std::chrono::nanoseconds(decision.deadline_ns)));
        break;
    }

    if (now - window_start >= std::chrono::seconds(10)) {
      REXLOG_INFO("[aaudio pace] 10 s: {} blocks released by the clock, {} skipped (queue at HI), {} restarts, "
                  "queue max {} blocks (ring + permits), device {}",
                  mixes, skips, restarts, queue_max, has_device ? "pulling" : "silent");
      mixes = skips = restarts = 0;
      queue_max = 0;
      window_start = now;
    }
  }
}

void PvzAAudioDriver::LogWindow(std::chrono::steady_clock::time_point now) {
  const double max_gap_ms = double(window_.max_gap_us) / 1000.0;
  const double silence_pct = window_.frames ? 100.0 * double(window_.silent_frames) / double(window_.frames) : 0.0;
  // The XRun count the system keeps for this stream (underruns it saw), next to the counters here.
  const int32_t xruns = stream_ ? AAudioStream_getXRunCount(stream_) : -1;
  REXLOG_INFO("[aaudio] 10 s: {} callbacks, {} frames with audio, {} of silence ({:.1f} %); queue {}-{} blocks (HI {}); "
              "longest gap between callbacks {:.2f} ms; XRuns so far {}",
              window_.callbacks, window_.frames - window_.silent_frames, window_.silent_frames, silence_pct,
              window_.min_queue == SIZE_MAX ? 0 : window_.min_queue, window_.max_queue, AUDIO_PACE_QUEUE_HI_BLOCKS,
              max_gap_ms, xruns);
  window_ = Window{};
  window_start_ = now;
}

void PvzAAudioDriver::ErrorCallback(AAudioStream* /*stream*/, void* user_data, aaudio_result_t error) {
  REXLOG_WARN("[aaudio] stream error: {}", AAudio_convertResultToText(error));
  if (error != AAUDIO_ERROR_DISCONNECTED) {
    return;
  }
  auto* self = static_cast<PvzAAudioDriver*>(user_data);
  if (!self || !self->running_.load(std::memory_order_acquire)) {
    return;
  }
  // One reopen at a time. AAudio does not allow closing or reopening from its own error callback, so this thread does it.
  if (self->reopening_.exchange(true, std::memory_order_acq_rel)) {
    return;
  }
  std::lock_guard<std::mutex> lock(self->control_);
  if (self->reopen_thread_.joinable()) {
    // The previous reopen has cleared reopening_, so it is at its last line. Joining it here is safe.
    self->reopen_thread_.join();
  }
  self->reopen_thread_ = std::thread([self]() {
    {
      std::lock_guard<std::mutex> inner(self->control_);
      self->CloseStream();
      if (self->running_.load(std::memory_order_acquire)) {
        if (self->OpenStream()) {
          REXLOG_INFO("[aaudio] stream reopened after a disconnect");
        } else {
          REXLOG_ERROR("[aaudio] stream could not be reopened: the game will play silence");
        }
      }
    }
    self->reopening_.store(false, std::memory_order_release);
  });
}

// ---------------------------------------------------------------------------
//  PvzAAudioSystem
// ---------------------------------------------------------------------------

class PvzAAudioSystem final : public rex::audio::AudioSystem {
 public:
  explicit PvzAAudioSystem(rex::runtime::FunctionDispatcher* function_dispatcher)
      : AudioSystem(function_dispatcher) {}

  rex::X_STATUS CreateDriver(size_t index, rex::thread::Semaphore* semaphore,
                        rex::audio::AudioDriver** out_driver) override {
    auto driver = std::make_unique<PvzAAudioDriver>(memory_, semaphore);
    if (driver->Initialize()) {
      *out_driver = driver.release();
      return X_STATUS_SUCCESS;
    }

    // AAudio would not open or start: the SDL driver the SDK already has, so the game still makes sound.
    REXLOG_WARN("[aaudio] AAudio did not start for client {}: falling back to the SDL audio driver", index);
    auto sdl = std::make_unique<rex::audio::sdl::SDLAudioDriver>(memory_, semaphore);
    if (!sdl->Initialize()) {
      sdl->Shutdown();
      return X_STATUS_UNSUCCESSFUL;
    }
    *out_driver = sdl.release();
    return X_STATUS_SUCCESS;
  }

  void DestroyDriver(rex::audio::AudioDriver* driver) override {
    if (auto* aaudio = dynamic_cast<PvzAAudioDriver*>(driver)) {
      aaudio->Shutdown();
      delete aaudio;
      return;
    }
    if (auto* sdl = dynamic_cast<rex::audio::sdl::SDLAudioDriver*>(driver)) {
      sdl->Shutdown();
      delete sdl;
    }
  }
};

}  // namespace

void ConfigureAudioBackend(rex::RuntimeConfig& config) {
  if (!REXCVAR_GET(pvz_android_aaudio)) {
    return;
  }
  config.audio_factory = [](rex::runtime::FunctionDispatcher* function_dispatcher)
      -> std::unique_ptr<rex::system::IAudioSystem> {
    return std::make_unique<PvzAAudioSystem>(function_dispatcher);
  };
  REXLOG_INFO("[aaudio] audio output: AAudio (pvz_android_aaudio on)");
}

}  // namespace pvz::audio
