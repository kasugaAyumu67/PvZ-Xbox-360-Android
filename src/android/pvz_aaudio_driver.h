// PvZ Android (2026-12-09): the game's audio goes to AAudio directly, not through SDL's audio stream.
// See pvz_aaudio_driver.cpp for why, and docs/ANDROID-PORT.md (sesion 8).
#pragma once

namespace rex {
struct RuntimeConfig;
}

namespace pvz::audio {

// Called from PvzApp::OnPreSetup: points the runtime's audio factory at the AAudio driver. When pvz_android_aaudio is
// off, nothing changes and the SDK's SDL driver is used.
void ConfigureAudioBackend(rex::RuntimeConfig& config);

}  // namespace pvz::audio
