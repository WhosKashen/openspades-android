# Native build of OpenSpades 0.1.3 for Android arm64-v8a.
# Produces: libmain.so (the game, entry point SDL_main), libSDL2.so, libopenal.so, libc++_shared.so
cmake_minimum_required(VERSION 3.22)
project(openspades_android C CXX ASM)

set(ANDROID_ROOT ${CMAKE_CURRENT_LIST_DIR}/../../../..)   # = android/
get_filename_component(ANDROID_ROOT ${ANDROID_ROOT} ABSOLUTE)
set(OS      ${ANDROID_ROOT}/openspades)                    # patched OpenSpades v0.1.3 tree
set(OSSRC   ${OS}/Sources)
set(TP      ${ANDROID_ROOT}/third_party)

if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
  message(FATAL_ERROR "This port is ARM64 only (arm64-v8a); got ${ANDROID_ABI}")
endif()

# ------------------------------------------------------------------ third party
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)

# SDL2 (shared: SDLActivity.java loads libSDL2.so)
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST OFF CACHE BOOL "" FORCE)
add_subdirectory(${TP}/SDL SDL2-build)

# SDL_image: built SHARED. (Built static it searches for a target SDL2::SDL2-static, which does
# not exist because SDL2 itself is shared -> "Could NOT find PrivateSDL2".) stb_image backend for
# PNG/JPG; TGA is built in. No vendored third-party libs are needed with the stb backend.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(SDL2IMAGE_BACKEND_STB ON CACHE BOOL "" FORCE)
set(SDL2IMAGE_SAMPLES OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_INSTALL OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_VENDORED OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_AVIF OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_JXL OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_TIF OFF CACHE BOOL "" FORCE)
set(SDL2IMAGE_WEBP OFF CACHE BOOL "" FORCE)
add_subdirectory(${TP}/SDL_image SDL2_image-build)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)   # everything below is static

# ogg / opus (static) ; opusfile compiled directly below (HTTP support disabled)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(INSTALL_DOCS OFF CACHE BOOL "" FORCE)
set(INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(INSTALL_CMAKE_PACKAGE_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory(${TP}/ogg ogg-build)
add_subdirectory(${TP}/opus opus-build)
add_library(opusfile STATIC
  ${TP}/opusfile/src/opusfile.c ${TP}/opusfile/src/info.c
  ${TP}/opusfile/src/internal.c ${TP}/opusfile/src/stream.c)
target_include_directories(opusfile PUBLIC ${TP}/opusfile/include ${TP}/opusfile/src)
target_compile_definitions(opusfile PRIVATE OP_DISABLE_HTTP OP_DISABLE_FLOAT_API=0 _GNU_SOURCE)
target_link_libraries(opusfile PUBLIC ogg opus)

# FreeType (static, minimal)
set(FT_DISABLE_ZLIB ON CACHE BOOL "" FORCE)
set(FT_DISABLE_BZIP2 ON CACHE BOOL "" FORCE)
set(FT_DISABLE_PNG ON CACHE BOOL "" FORCE)
set(FT_DISABLE_HARFBUZZ ON CACHE BOOL "" FORCE)
set(FT_DISABLE_BROTLI ON CACHE BOOL "" FORCE)
add_subdirectory(${TP}/freetype freetype-build)

# libcurl (static, HTTP only: used for the server list; no TLS library needed)
set(BUILD_CURL_EXE OFF CACHE BOOL "" FORCE)
set(CURL_ENABLE_SSL OFF CACHE BOOL "" FORCE)
set(CURL_USE_OPENSSL OFF CACHE BOOL "" FORCE)
set(CURL_USE_LIBPSL OFF CACHE BOOL "" FORCE)
set(CURL_USE_LIBSSH2 OFF CACHE BOOL "" FORCE)
set(CURL_USE_LIBSSH OFF CACHE BOOL "" FORCE)
set(USE_LIBIDN2 OFF CACHE BOOL "" FORCE)
set(CURL_ZLIB OFF CACHE STRING "" FORCE)
set(CURL_BROTLI OFF CACHE BOOL "" FORCE)
set(CURL_ZSTD OFF CACHE BOOL "" FORCE)
set(HTTP_ONLY ON CACHE BOOL "" FORCE)
set(CURL_DISABLE_INSTALL ON CACHE BOOL "" FORCE)
add_subdirectory(${TP}/curl curl-build)

# OpenAL Soft (SHARED, must be named libopenal.so: OpenSpades dlopen()s it at runtime)
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(LIBTYPE SHARED CACHE STRING "" FORCE)
set(ALSOFT_UTILS OFF CACHE BOOL "" FORCE)
set(ALSOFT_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ALSOFT_TESTS OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL OFF CACHE BOOL "" FORCE)
set(ALSOFT_NO_CONFIG_UTIL ON CACHE BOOL "" FORCE)
set(ALSOFT_REQUIRE_OPENSL ON CACHE BOOL "" FORCE)
add_subdirectory(${TP}/openal openal-build)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# ------------------------------------------------------------------ AngelScript 2.38 (ARM64)
file(GLOB AS_CORE ${OSSRC}/AngelScript/source/*.cpp)
set(AS_ADDONS
  ${OSSRC}/AngelScript/addons/scriptany.cpp
  ${OSSRC}/AngelScript/addons/scriptarray.cpp
  ${OSSRC}/AngelScript/addons/scriptbuilder.cpp
  ${OSSRC}/AngelScript/addons/scriptdictionary.cpp
  ${OSSRC}/AngelScript/addons/scripthandle.cpp
  ${OSSRC}/AngelScript/addons/scripthelper.cpp
  ${OSSRC}/AngelScript/addons/scriptmath.cpp
  ${OSSRC}/AngelScript/addons/scriptmathcomplex.cpp
  ${OSSRC}/AngelScript/addons/scriptstdstring.cpp
  ${OSSRC}/AngelScript/addons/scriptstdstring_utils.cpp
  ${OSSRC}/AngelScript/addons/weakref.cpp)
add_library(angelscript STATIC ${AS_CORE} ${AS_ADDONS}
  ${OSSRC}/AngelScript/source/as_callfunc_arm64_gcc.S)
target_include_directories(angelscript PUBLIC ${OSSRC}/AngelScript/include ${OSSRC}/AngelScript/addons)
target_compile_options(angelscript PRIVATE -w -O2 -fPIC)
# AngelScript >= 2.33 add-ons only register get_length/set_length (what OpenSpades' scripts use as
# 'str.length' / 'arr.length') when AS_USE_ACCESSORS=1. Define it for the library and its users.
target_compile_definitions(angelscript PUBLIC AS_USE_ACCESSORS=1)
# NOTE: AS_MAX_PORTABILITY must NOT be defined: OpenSpades binds natively (asCALL_CDECL/THISCALL).

# ------------------------------------------------------------------ OpenSpades engine
file(GLOB_RECURSE ENGINE_FILES CONFIGURE_DEPENDS
  ${OSSRC}/Audio/*.cpp ${OSSRC}/Client/*.cpp
  ${OSSRC}/Core/*.cpp ${OSSRC}/Core/*.c
  ${OSSRC}/Draw/*.cpp ${OSSRC}/Gui/*.cpp ${OSSRC}/ScriptBindings/*.cpp
  ${OSSRC}/ENet/*.c ${OSSRC}/kiss_fft130/*.c ${OSSRC}/json/*.cpp ${OSSRC}/unzip/*.c)
# not used on Android: Windows/Fltk preference importer & Mumble positional-audio link are
# guarded by _WIN32 inside the files themselves, so nothing needs excluding by name.

# OpenSpades.h (normally generated by the upstream top-level CMakeLists)
set(OpenSpades_VERSION_MAJOR 0)
set(OpenSpades_VERSION_MINOR 1)
set(OpenSpades_VERSION_REVISION 3)
set(OPENSPADES_EXTRATITLE " (Android arm64)")
set(OPENSPADES_COMPILER "${CMAKE_CXX_COMPILER_ID} ${CMAKE_CXX_COMPILER_VERSION}")
set(SDL_VERSION_STRING "2.30.8")
set(ZLIB_VERSION_STRING "ndk")
set(CURL_VERSION_STRING "8.10.1")
set(RESDIR "")
set(CMAKE_INSTALL_PREFIX "/")
set(OPENSPADES_INSTALL_RESOURCES "Resources")
configure_file(${OS}/OpenSpades.h.in ${CMAKE_CURRENT_BINARY_DIR}/gen/OpenSpades.h)

# SDL's Android glue expects the app to be a SHARED library named "main" exporting SDL_main
add_library(main SHARED ${ENGINE_FILES})
target_include_directories(main PRIVATE
  ${CMAKE_CURRENT_BINARY_DIR}/gen
  ${OSSRC} ${OSSRC}/ENet/include ${OSSRC}/json/include
  ${TP}/SDL/include ${TP}/SDL_image/include
  ${TP}/freetype/include ${TP}/curl/include)
# -std=gnu++11 / -frtti are C++-only flags: clang errors on them for the C files (ENet, kiss_fft, unzip)
target_compile_options(main PRIVATE -w -O2 -fPIC -fexceptions
  $<$<COMPILE_LANGUAGE:CXX>:-std=gnu++11> $<$<COMPILE_LANGUAGE:CXX>:-frtti>)
target_compile_definitions(main PRIVATE
  # ENet: bionic has all of these (gethostbyname_r deliberately omitted -> ENet falls back)
  HAS_FCNTL=1 HAS_POLL=1 HAS_INET_PTON=1 HAS_INET_NTOP=1 HAS_MSGHDR_FLAGS=1 HAS_SOCKLEN_T=1
  CURL_STATICLIB)
# C files must not get -std=gnu++11
set_source_files_properties(${OSSRC}/ENet/callbacks.c PROPERTIES LANGUAGE C)

find_library(LOG_LIB log)
find_library(GLES3_LIB GLESv3)
find_library(EGL_LIB EGL)
find_library(ANDROID_LIB android)
target_link_libraries(main PRIVATE
  SDL2 SDL2_image angelscript opusfile freetype libcurl_static
  ${GLES3_LIB} ${EGL_LIB} ${ANDROID_LIB} ${LOG_LIB} z dl)
# make sure libopenal.so gets built and packaged next to libmain.so
add_dependencies(main OpenAL)
