# Plants vs. Zombies: Console Edition, Android build (ReXGlue v0.10.0).
# The desktop build is the root CMakeLists.txt; this one builds libmain.so for the phone and leaves out
# the Windows-only sources. Structure follows the Earthworm Jim HD Android port (ewj/android_v010).
#
# Inputs from CI (see .github/workflows/android.yml):
#   -Drexglue_DIR=<sdk prefix>/lib/cmake/rexglue   -DCMAKE_FIND_ROOT_PATH=<sdk prefix>
#   -DREXGLUE_HOST_TOOL=<host rexglue 0.10.0>      the codegen runs on the build machine, not on the phone
#   The translated game is in generated/default (pvz_manifest.toml, same codegen as the desktop build).
cmake_minimum_required(VERSION 3.25)
project(pvz_android LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT ANDROID)
    message(FATAL_ERROR "native-android is the Android build only. The desktop build is the root CMakeLists.txt.")
endif()

set(PVZ_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/..)

find_package(rexglue 0.10.0 REQUIRED CONFIG)

# Content lock, as the desktop build does (src/game_content_lock.h.in).
file(READ "${PVZ_ROOT}/config/game.lock.json" PVZ_GAME_LOCK)
foreach(key title_id xex_sha256 main_pak_sha256 en_pak_sha256)
    string(JSON PVZ_${key} GET "${PVZ_GAME_LOCK}" ${key})
endforeach()
configure_file(${PVZ_ROOT}/src/game_content_lock.h.in ${CMAKE_CURRENT_BINARY_DIR}/game_content_lock.h @ONLY)

# The host rexglue binary runs the codegen (CI does it before CMake). Here it only tells CMake where it is.
set(REXGLUE_HOST_TOOL "" CACHE FILEPATH "Host rexglue binary for codegen when cross-compiling")
if(REXGLUE_HOST_TOOL)
    set_target_properties(rex::rexglue PROPERTIES
        IMPORTED_LOCATION_RELEASE "${REXGLUE_HOST_TOOL}"
        IMPORTED_LOCATION "${REXGLUE_HOST_TOOL}")
endif()

# Translated game code (CI generates it into generated/default, the folder main.cpp includes from).
set(PVZ_GEN_DIR "${PVZ_ROOT}/generated/default")
if(NOT EXISTS "${PVZ_GEN_DIR}/sources.cmake")
    message(FATAL_ERROR "No generated sources in ${PVZ_GEN_DIR}: run the codegen (CI step 'Translate the game') first.")
endif()
include("${PVZ_GEN_DIR}/sources.cmake")
add_library(pvz_recomp OBJECT ${GENERATED_SOURCES})
target_include_directories(pvz_recomp PRIVATE ${PVZ_GEN_DIR} ${PVZ_ROOT})
target_link_libraries(pvz_recomp PRIVATE rex::runtime)
rexglue_apply_target_settings(pvz_recomp)

# The game's own sources: the desktop list minus deterministic_replay.cpp (it includes Windows.h unguarded).
# Everything else compiles on Android: the Windows parts sit behind _WIN32 with working non-Windows branches.
set(PVZ_SOURCES
    src/native/b001_widget.cpp
    src/native/b002_gamepad.cpp
    src/native/b003_widget_container.cpp
    src/native/b005_scrollbar.cpp
    src/native/b008_dialog.cpp
    src/native/b014_buttons.cpp
    src/native/b018_edit_widget.cpp
    src/native/b010_data.cpp
    src/native/b013_widget_manager.cpp
    src/native/b017_bigint.cpp
    src/native/replacement.cpp
    src/native/render_trace.cpp
    src/native/tool_rect.cpp
    src/native/pixel_to_grid_x.cpp
    src/gamepad_repeat.cpp
    src/main.cpp
    src/crt_compat.cpp
    src/camera_compat.cpp
    src/mouse_bridge.cpp
    src/challenge_mouse.cpp
    src/bonus_games.cpp
    src/service_mouse.cpp
    src/frame_capture.cpp
    src/hitch_profiler.cpp
    src/input_replay.cpp
    src/state_dump.cpp
    src/replay_fixtures.cpp
    src/input_backend.cpp
    src/windows_identity.cpp
    src/display_sync.cpp
    src/game_settings.cpp
    src/key_bindings.cpp
    src/render_scale.cpp
    src/pc_menus.cpp
    src/game_edition.cpp
    src/controller_assets.cpp
    src/pc_game_fixes.cpp
    src/audio_fixes.cpp
    src/audio_diagnostics.cpp
    src/seed_image_fixes.cpp
    src/startup_video.cpp
)
list(TRANSFORM PVZ_SOURCES PREPEND "${PVZ_ROOT}/")

add_library(pvz SHARED ${PVZ_SOURCES} ${PVZ_ROOT}/third_party/hash/sha256.cpp android_input_pvz.cpp)
# SDLActivity loads libmain.so and calls SDL_main in it (rexglue_configure_target adds the SDK's SDL entry point).
set_target_properties(pvz PROPERTIES OUTPUT_NAME main)
target_compile_definitions(pvz PRIVATE PVZ_ANDROID=1)
target_include_directories(pvz PRIVATE
    ${PVZ_ROOT}
    ${PVZ_ROOT}/src
    ${PVZ_GEN_DIR}
    ${CMAKE_CURRENT_BINARY_DIR})
target_link_libraries(pvz PRIVATE pvz_recomp rex::runtime log android)
rexglue_configure_target(pvz GPU_PLUGINS xenos)
