// PvZ Android (2026-12-09): host test of the pipeline-cache file helpers that patch 0014 adds to ReXGlue 0.10.0
// (include/rex/graphics/vulkan/pipeline_cache_file.h). The Vulkan calls are not here: they need the driver.
// Build from the repo root, with the SDK tree (its include/ folder):
//   g++ -std=c++17 -Wall -Wextra -O1 -I <sdk>/include -o /tmp/pcf tests/sdk_patches/test_pipeline_cache_file.cpp && /tmp/pcf
#include <rex/graphics/vulkan/pipeline_cache_file.h>

#include <cstdio>
#include <cstring>
#include <filesystem>
#include <string>

namespace fs = std::filesystem;
using namespace rex::graphics::vulkan;

static int failures = 0;
#define CHECK(cond, ...)                                  \
  do {                                                    \
    if (!(cond)) {                                        \
      ++failures;                                         \
      std::printf("FAIL line %d: ", __LINE__);            \
      std::printf(__VA_ARGS__);                           \
      std::printf("\n");                                  \
    }                                                     \
  } while (0)

int main() {
  const fs::path dir = fs::temp_directory_path() / "pvz_pcf_test";
  fs::remove_all(dir);
  fs::create_directories(dir);
  const fs::path file = dir / "00004D5307.vkpc";

  // 1. A missing file reads as empty (a first start).
  CHECK(ReadPipelineCacheFile(file).empty(), "missing file must read empty");

  // 2. Write, then read back the same bytes.
  std::string payload = "VKPC-header-and-some-binary-\x01\x02\x03\xff";
  payload.push_back('\0');
  CHECK(WritePipelineCacheFileAtomic(file, payload.data(), payload.size()), "write failed");
  auto back = ReadPipelineCacheFile(file);
  CHECK(back.size() == payload.size() && std::memcmp(back.data(), payload.data(), payload.size()) == 0,
        "read back differs: %zu bytes", back.size());

  // 3. The temporary file is gone after a successful write.
  CHECK(!fs::exists(fs::path(file.string() + ".tmp")), "temporary file left behind");

  // 4. A second write replaces the first completely (a shorter payload leaves no tail of the old one).
  const std::string shorter = "new";
  CHECK(WritePipelineCacheFileAtomic(file, shorter.data(), shorter.size()), "second write failed");
  back = ReadPipelineCacheFile(file);
  CHECK(back.size() == shorter.size() && std::memcmp(back.data(), shorter.data(), shorter.size()) == 0,
        "second write left old bytes: %zu", back.size());

  // 5. A write that cannot be made (directory missing) reports failure and leaves nothing.
  const fs::path bad = dir / "no_such_dir" / "x.vkpc";
  CHECK(!WritePipelineCacheFileAtomic(bad, "x", 1), "write into a missing directory must fail");
  CHECK(!fs::exists(fs::path(bad.string() + ".tmp")), "failed write left a temporary file");

  // 6. An empty payload is a valid (empty) cache file: read returns empty, the caller starts empty too.
  CHECK(WritePipelineCacheFileAtomic(file, "", 0), "empty write failed");
  CHECK(ReadPipelineCacheFile(file).empty(), "empty file must read empty");

  fs::remove_all(dir);
  if (failures == 0) std::printf("ALL PIPELINE CACHE FILE CHECKS PASSED (0 failures)\n");
  else std::printf("%d FAILURES\n", failures);
  return failures ? 1 : 0;
}
