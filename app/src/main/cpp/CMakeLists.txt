cmake_minimum_required(VERSION 3.22.1)
project(mobilkrofon LANGUAGES C)

# The unmodified upstream source is fetched only at build time. An offline
# checkout can be supplied with -DFETCHCONTENT_SOURCE_DIR_LAME=/path/to/lame.
include(FetchContent)
FetchContent_Declare(lame
    URL https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz
    URL_HASH SHA256=ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e
    TLS_VERIFY ON)
FetchContent_MakeAvailable(lame)

# Only the encoder. MP3 decoding is performed by the platform, not mpglib.
file(GLOB encoder_files "${lame_SOURCE_DIR}/libmp3lame/*.c")
list(REMOVE_ITEM encoder_files "${lame_SOURCE_DIR}/libmp3lame/mpglib_interface.c")
add_library(mp3lame SHARED ${encoder_files})
target_include_directories(mp3lame PUBLIC "${lame_SOURCE_DIR}/include")
target_compile_definitions(mp3lame PRIVATE
    STDC_HEADERS=1 HAVE_STDINT_H=1 HAVE_ERRNO_H=1 HAVE_FCNTL_H=1
    LAME_LIBRARY_BUILD=1 NDEBUG=1 ieee754_float32_t=float)
target_compile_options(mp3lame PRIVATE -O2 -fno-strict-aliasing)
target_link_libraries(mp3lame PRIVATE m)

add_library(mobilkrofon_mp3 SHARED mp3.c)
target_link_libraries(mobilkrofon_mp3 PRIVATE mp3lame)
foreach(lib mp3lame mobilkrofon_mp3)
    target_link_options(${lib} PRIVATE "-Wl,-z,max-page-size=16384")
endforeach()
