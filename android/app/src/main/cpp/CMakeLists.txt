cmake_minimum_required(VERSION 3.22.1)
project(straw_native C)

# libstrawmedia.so: the MP3 encoder and the Opus decoder Straw needs in-process
# (SDD 7.5). Android's own MediaCodec decoders run in another process and take
# about 1 ms per audio packet, which made MP3 conversion three times slower.

# Opus 1.4 (BSD-3-Clause): static, float build with its NEON paths.
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_subdirectory(opus EXCLUDE_FROM_ALL)
target_compile_options(opus PRIVATE -O2 -w -ffunction-sections -fdata-sections)

# LAME 3.100 MP3 encoder (LGPL-2.0-or-later), only the encoder sources.
file(GLOB LAME_SRC ${CMAKE_CURRENT_SOURCE_DIR}/lame/*.c)

add_library(strawmedia SHARED ${LAME_SRC} straw_lame_jni.c straw_opus_jni.c)
target_include_directories(strawmedia PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/lame)
target_compile_definitions(strawmedia PRIVATE STDC_HEADERS HAVE_STDINT_H HAVE_LIMITS_H ieee754_float32_t=float)
target_compile_options(strawmedia PRIVATE -O2 -w -fvisibility=hidden -ffunction-sections -fdata-sections)
target_link_libraries(strawmedia opus m log)
target_link_options(strawmedia PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384)
