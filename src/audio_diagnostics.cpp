#include <rex/hook.h>
#include <rex/cvar.h>
#include <rex/logging.h>
#include <rex/runtime.h>
#include <rex/audio/audio_system.h>
#include <algorithm>
#include <bit>
#include <chrono>
#include <cmath>

// pvz_audio_trace (also switched on by the launcher's performance log): once per second, one line with how often
// the game's audio worker handed a block to the device path, the longest and the number of long gaps between
// two hand-offs (a gap above 20 ms is an audible crackle in the making when the device runs out), and the output's RMS.
REXCVAR_DEFINE_BOOL(pvz_audio_trace, false, "Diagnostics", "Measure PCM output energy and submission gaps once per second");

namespace {
constexpr uint32_t kBlocksPerSecond = 188;  // 256-sample blocks at 48 kHz
constexpr double kLongGapMs = 20.0;

struct AudioWindow {
  std::chrono::steady_clock::time_point last{};
  double energy = 0, max_gap_ms = 0;
  uint32_t blocks = 0, long_gaps = 0;
} window;
}  // namespace

REX_HOOK_RAW(__imp__XAudioSubmitRenderDriverFrame) {
  const auto driver = ctx.r3.u32, samples = ctx.r4.u32;
  if (REXCVAR_GET(pvz_audio_trace)) {
    const auto now = std::chrono::steady_clock::now();
    if (window.last != std::chrono::steady_clock::time_point{}) {
      const double gap = std::chrono::duration<double, std::milli>(now - window.last).count();
      window.max_gap_ms = std::max(window.max_gap_ms, gap);
      if (gap > kLongGapMs) ++window.long_gaps;
    }
    window.last = now;
    const auto* data = rex::system::kernel_memory()->TranslateVirtual<const uint32_t*>(samples);
    for (int i = 0; i < 1536; ++i) {
      const float value = std::bit_cast<float>(__builtin_bswap32(data[i]));
      if (std::isfinite(value)) window.energy += double(value) * value;
    }
    if (++window.blocks == kBlocksPerSecond) {
      REXLOG_INFO("PvZ audio 1 s: blocks {}, longest gap {:.1f} ms, gaps over {:.0f} ms {}, RMS {:.4f}", kBlocksPerSecond,
                  window.max_gap_ms, kLongGapMs, window.long_gaps,
                  std::sqrt(window.energy / (kBlocksPerSecond * 1536.0)));
      window = AudioWindow{window.last, 0, 0, 0, 0};
    }
  }
  auto* audio = static_cast<rex::audio::AudioSystem*>(rex::system::kernel_state()->emulator()->audio_system());
  audio->SubmitFrame(driver & 0xFFFF, samples); ctx.r3.u64 = 0;
}
