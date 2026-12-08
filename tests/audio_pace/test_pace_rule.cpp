// PvZ Android (2026-12-08): host test of the clock-pacer rule (src/android/audio_pace.h). Pure logic: no device, no
// SDK. Build from the repo root:
//   g++ -std=c++17 -O2 -Wall -Wextra -Isrc/android -o /tmp/pace_rule tests/audio_pace/test_pace_rule.cpp && /tmp/pace_rule
#include "audio_pace.h"
#include <cstdint>
#include <cstdio>

static int failures = 0;
#define CHECK(cond, ...)                                  \
  do {                                                    \
    if (!(cond)) {                                        \
      ++failures;                                         \
      std::printf("FAIL %s:%d: ", __FILE__, __LINE__);    \
      std::printf(__VA_ARGS__);                           \
      std::printf("\n");                                  \
    }                                                     \
  } while (0)

// The mixer's cadence: a deadline every 16e6/3 ns, and a guest block per deadline.
static const uint64_t kPeriod = AUDIO_PACE_PERIOD_NUM_NS / AUDIO_PACE_PERIOD_DENOM;  // 5,333,333 ns

// 1. Deadlines do not drift: 1e6 periods land exactly on anchor + n * 16e6 / 3.
static void TestNoDrift() {
  audio_pace_state s;
  audio_pace_init(&s, 1000);
  s.period_idx = 1000000;
  uint64_t expected = 1000 + (1000000ULL * AUDIO_PACE_PERIOD_NUM_NS) / AUDIO_PACE_PERIOD_DENOM;
  CHECK(audio_pace_deadline(&s) == expected, "deadline drift: %llu != %llu",
        (unsigned long long)audio_pace_deadline(&s), (unsigned long long)expected);
}

// 2. Before the deadline with room in the queue: sleep until it.
static void TestSleepsUntilDeadline() {
  audio_pace_state s;
  audio_pace_init(&s, 0);
  s.period_idx = 1;
  audio_pace_decision d = audio_pace_decide(&s, 0, AUDIO_PACE_QUEUE_LO_BLOCKS, true);
  CHECK(d.action == AUDIO_PACE_ACTION_SLEEP, "expected SLEEP before the deadline");
  CHECK(d.sleep_ns == kPeriod, "sleep %llu != one period", (unsigned long long)d.sleep_ns);
}

// 3. A device queue above HI skips the period (the device runs slower than the host).
static void TestSkipAboveHigh() {
  audio_pace_state s;
  audio_pace_init(&s, 0);
  s.period_idx = 1;
  audio_pace_decision d = audio_pace_decide(&s, kPeriod, AUDIO_PACE_QUEUE_HI_BLOCKS, true);
  CHECK(d.action == AUDIO_PACE_ACTION_SKIP, "expected SKIP at HI blocks");
}

// 4. A device queue below LO restarts the cadence at now (the device runs faster, or just started).
static void TestRestartBelowLow() {
  audio_pace_state s;
  audio_pace_init(&s, 0);
  s.period_idx = 5;
  audio_pace_decision d = audio_pace_decide(&s, 100, 0, true);
  CHECK(d.reanchored, "expected a restart below LO");
  CHECK(s.anchor_ns == 100, "anchor should move to now");
}

// 5. A stall of more than STALL_PERIODS restarts at now instead of mixing a burst of backlog.
static void TestStallRestart() {
  audio_pace_state s;
  audio_pace_init(&s, 0);
  s.period_idx = 1;
  const uint64_t now = kPeriod * (AUDIO_PACE_STALL_PERIODS + 3);
  audio_pace_decision d = audio_pace_decide(&s, now, AUDIO_PACE_QUEUE_LO_BLOCKS, true);
  CHECK(d.reanchored && s.anchor_ns == now, "a stall must re-anchor at now");
  CHECK(d.action != AUDIO_PACE_ACTION_MIX || d.deadline_ns == 0, "no backlog burst after a stall");
}

// 6. Timeline model: the device pulls two blocks every two periods (the case that made pairs on macOS SDL). The
// guest mixes one block per MIX decision. With the clock pacer, paired blocks (two mixes less than half a period
// apart) must stay rare; s4ep1's A/B measured about 2 % with the same rule.
static void TestNoPairsAgainstDoubleDevice() {
  audio_pace_state s;
  audio_pace_init(&s, 0);
  uint64_t now = 0, last_mix = 0, next_pull = 2 * kPeriod;
  uint32_t queued = 0, pairs = 0, blocks = 0;
  for (int step = 0; step < 2000000 && blocks < 3000; ++step) {
    if (now >= next_pull) {  // device events happen in time order, before the guest decides
      queued -= queued >= 2 ? 2 : queued;
      next_pull += 2 * kPeriod;
    }
    audio_pace_decision d = audio_pace_decide(&s, now, queued, true);
    if (d.action == AUDIO_PACE_ACTION_MIX) {
      if (blocks > 0 && now - last_mix < kPeriod / 2) ++pairs;
      last_mix = now;
      ++blocks;
      ++queued;
    } else if (d.action == AUDIO_PACE_ACTION_SKIP) {
      now = audio_pace_deadline(&s);  // the skipped period; the next decision uses the next deadline
    } else {
      // Sleep to the deadline, but never past the device's next pull.
      now = next_pull < d.deadline_ns ? next_pull : d.deadline_ns;
    }
  }
  std::printf("pairs %u of %u blocks (device pulls two at a time every two periods)\n", pairs, blocks);
  CHECK(blocks >= 3000, "the simulation did not mix enough blocks (%u)", blocks);
  CHECK(pairs * 100 < blocks * 5, "too many paired blocks: %u of %u", pairs, blocks);
}

int main() {
  TestNoDrift();
  TestSleepsUntilDeadline();
  TestSkipAboveHigh();
  TestRestartBelowLow();
  TestStallRestart();
  TestNoPairsAgainstDoubleDevice();
  if (failures == 0) std::printf("ALL PACE RULE CHECKS PASSED (0 failures)\n");
  else std::printf("%d FAILURES\n", failures);
  return failures ? 1 : 0;
}
