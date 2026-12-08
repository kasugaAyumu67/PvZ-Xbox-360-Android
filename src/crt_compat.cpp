// Clang 20 emits the C23 roundevenf symbol, which Windows UCRT does not export.
// x86: the SSE4.1 instruction, as before. Other CPUs (Android arm64): the compiler builtin with the default
// rounding mode (round to nearest, ties to even), which is the same operation.
#if defined(__x86_64__) || defined(__i386__) || defined(_M_X64)
#include <smmintrin.h>

extern "C" __attribute__((target("sse4.1"))) float roundevenf(float value) {
  const __m128 input = _mm_set_ss(value);
  return _mm_cvtss_f32(_mm_round_ss(input, input,
      _MM_FROUND_TO_NEAREST_INT | _MM_FROUND_NO_EXC));
}

#else

extern "C" float roundevenf(float value) {
  return __builtin_nearbyintf(value);
}

#endif
