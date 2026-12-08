// Touch controls, native side. The Android overlay (TouchOverlay.kt) sends a right-button press or a key press
// through NativeBridge; they are pushed to SDL as ordinary mouse and keyboard events, so the game's own input
// handling takes them and the game code is not changed. Taps on the screen itself already arrive as left
// clicks: SDL turns touches into mouse events.
#if defined(__ANDROID__)

#include <SDL3/SDL.h>
#include <jni.h>

namespace {

// The game window (the only one this app creates).
SDL_WindowID GameWindowId() {
  int count = 0;
  SDL_Window** windows = SDL_GetWindows(&count);
  const SDL_WindowID id = (windows && count > 0) ? SDL_GetWindowID(windows[0]) : 0;
  SDL_free(windows);
  return id;
}

}  // namespace

extern "C" {

// NativeBridge.mouseButtonNative(button, down). The button is an SDL button number (SDL_BUTTON_RIGHT = 3).
// The position is the last one SDL knows: a tap on the lawn moves the pointer there, the button acts on it.
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_mouseButtonNative(JNIEnv*, jclass, jint button, jboolean down) {
  float x = 0.0f, y = 0.0f;
  SDL_GetMouseState(&x, &y);
  SDL_Event event{};
  event.type = down ? SDL_EVENT_MOUSE_BUTTON_DOWN : SDL_EVENT_MOUSE_BUTTON_UP;
  event.button.timestamp = SDL_GetTicksNS();
  event.button.windowID = GameWindowId();
  event.button.which = 0;
  event.button.button = static_cast<Uint8>(button);
  event.button.down = down == JNI_TRUE;
  event.button.clicks = 1;
  event.button.x = x;
  event.button.y = y;
  SDL_PushEvent(&event);
}

// NativeBridge.keyNative(scancode, down). Scancodes are SDL's (X = 27, Escape = 41).
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_keyNative(JNIEnv*, jclass, jint scancode, jboolean down) {
  SDL_Event event{};
  event.type = down ? SDL_EVENT_KEY_DOWN : SDL_EVENT_KEY_UP;
  event.key.timestamp = SDL_GetTicksNS();
  event.key.windowID = GameWindowId();
  event.key.scancode = static_cast<SDL_Scancode>(scancode);
  event.key.key = SDL_GetKeyFromScancode(event.key.scancode, SDL_KMOD_NONE, false);
  event.key.mod = SDL_KMOD_NONE;
  event.key.down = down == JNI_TRUE;
  event.key.repeat = false;
  SDL_PushEvent(&event);
}

}  // extern "C"

#endif  // __ANDROID__
