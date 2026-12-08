// Touch controls, native side. The Android layer (TouchOverlay.kt) turns every finger into mouse events in window
// coordinates, and its buttons into right-click, keys and a virtual controller's A button. The game's own input
// handling takes them unchanged: they are ordinary SDL mouse, keyboard and joystick events.
#if defined(__ANDROID__)

#include <SDL3/SDL.h>
#include <jni.h>

namespace {

SDL_Joystick* g_pad = nullptr;
float g_last_x = 0.0f, g_last_y = 0.0f;

// The game window (the only one this app creates).
SDL_WindowID GameWindowId() {
  int count = 0;
  SDL_Window** windows = SDL_GetWindows(&count);
  const SDL_WindowID id = (windows && count > 0) ? SDL_GetWindowID(windows[0]) : 0;
  SDL_free(windows);
  return id;
}

void PushMouseButton(int button, bool down, float x, float y) {
  SDL_Event event{};
  event.type = down ? SDL_EVENT_MOUSE_BUTTON_DOWN : SDL_EVENT_MOUSE_BUTTON_UP;
  event.button.timestamp = SDL_GetTicksNS();
  event.button.windowID = GameWindowId();
  event.button.which = 0;
  event.button.button = static_cast<Uint8>(button);
  event.button.down = down;
  event.button.clicks = 1;
  event.button.x = x;
  event.button.y = y;
  SDL_PushEvent(&event);
}

// The virtual controller: attached on first use, if SDL's joystick subsystem is running.
bool EnsurePad() {
  if (g_pad) return true;
  if (!SDL_WasInit(SDL_INIT_JOYSTICK)) return false;
  SDL_VirtualJoystickDesc desc;
  SDL_INIT_INTERFACE(&desc);
  desc.type = SDL_JOYSTICK_TYPE_GAMEPAD;
  desc.naxes = SDL_GAMEPAD_AXIS_COUNT;
  desc.nbuttons = SDL_GAMEPAD_BUTTON_COUNT;
  desc.name = "PvZ touch controls";
  const SDL_JoystickID id = SDL_AttachVirtualJoystick(&desc);
  if (!id) return false;
  g_pad = SDL_OpenJoystick(id);
  if (!g_pad) SDL_DetachVirtualJoystick(id);
  return g_pad != nullptr;
}

}  // namespace

extern "C" {

// NativeBridge.mouseMoveNative(x, y): the pointer moved to (x, y) in window pixels (a drag, or a finger on the screen).
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_mouseMoveNative(JNIEnv*, jclass, jfloat x, jfloat y) {
  SDL_Event event{};
  event.type = SDL_EVENT_MOUSE_MOTION;
  event.motion.timestamp = SDL_GetTicksNS();
  event.motion.windowID = GameWindowId();
  event.motion.which = 0;
  event.motion.state = 0;
  event.motion.x = x;
  event.motion.y = y;
  event.motion.xrel = x - g_last_x;
  event.motion.yrel = y - g_last_y;
  g_last_x = x;
  g_last_y = y;
  SDL_PushEvent(&event);
}

// NativeBridge.mouseButtonNative(button, down, x, y): SDL button numbers (left = 1, right = 3) at a window position.
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_mouseButtonNative(JNIEnv*, jclass, jint button, jboolean down,
                                                                      jfloat x, jfloat y) {
  g_last_x = x;
  g_last_y = y;
  PushMouseButton(button, down == JNI_TRUE, x, y);
}

// NativeBridge.keyNative(scancode, down): SDL scancodes (X = 27, Escape = 41).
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

// NativeBridge.padNative(buttons): the controller's state. Bit 0x1000 is A (the only button on the touch layer).
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_padNative(JNIEnv*, jclass, jint buttons) {
  if (!EnsurePad()) return;
  SDL_SetJoystickVirtualButton(g_pad, static_cast<Uint8>(SDL_GAMEPAD_BUTTON_SOUTH), (buttons & 0x1000) != 0);
}

}  // extern "C"

#endif  // __ANDROID__
