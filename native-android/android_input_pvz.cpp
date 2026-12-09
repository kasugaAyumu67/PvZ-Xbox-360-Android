// Touch controls, native side. The Android layer (TouchOverlay.kt) turns every finger into mouse events in window
// coordinates, and its buttons into right-click, keys and a virtual controller's A button. The game's own input
// handling takes them unchanged: they are ordinary SDL mouse, keyboard and joystick events.
#if defined(__ANDROID__)

#include <SDL3/SDL.h>
#include <jni.h>

namespace {

SDL_Joystick* g_pad = nullptr;
float g_last_x = 0.0f, g_last_y = 0.0f;

// XInput button bits (the game's pad state) and the SDL gamepad button each one drives on the virtual pad.
struct PadBit {
  uint32_t bit;
  SDL_GamepadButton button;
};
constexpr PadBit kPadBits[] = {
    {0x0001, SDL_GAMEPAD_BUTTON_DPAD_UP},       {0x0002, SDL_GAMEPAD_BUTTON_DPAD_DOWN},
    {0x0004, SDL_GAMEPAD_BUTTON_DPAD_LEFT},     {0x0008, SDL_GAMEPAD_BUTTON_DPAD_RIGHT},
    {0x0010, SDL_GAMEPAD_BUTTON_START},         {0x0020, SDL_GAMEPAD_BUTTON_BACK},
    {0x0100, SDL_GAMEPAD_BUTTON_LEFT_SHOULDER}, {0x0200, SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER},
    {0x1000, SDL_GAMEPAD_BUTTON_SOUTH},         {0x2000, SDL_GAMEPAD_BUTTON_EAST},
    {0x4000, SDL_GAMEPAD_BUTTON_WEST},          {0x8000, SDL_GAMEPAD_BUTTON_NORTH},
};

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

// NativeBridge.padNative(buttons): the controller's state as XInput bits (what the game reads, see input_backend).
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_padNative(JNIEnv*, jclass, jint buttons) {
  if (!EnsurePad()) return;
  for (const PadBit& pad_bit : kPadBits) {
    SDL_SetJoystickVirtualButton(g_pad, static_cast<Uint8>(pad_bit.button), (buttons & pad_bit.bit) != 0);
  }
}

// NativeBridge.padAxisNative(lx, ly): the left stick, -32767..32767 (up is negative y, as SDL reports it).
JNIEXPORT void JNICALL Java_com_pvz_hd_NativeBridge_padAxisNative(JNIEnv*, jclass, jint lx, jint ly) {
  if (!EnsurePad()) return;
  SDL_SetJoystickVirtualAxis(g_pad, SDL_GAMEPAD_AXIS_LEFTX, static_cast<Sint16>(lx));
  SDL_SetJoystickVirtualAxis(g_pad, SDL_GAMEPAD_AXIS_LEFTY, static_cast<Sint16>(ly));
}

}  // extern "C"

#endif  // __ANDROID__
