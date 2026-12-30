cmake_minimum_required(VERSION 3.22.1)
project(sideband_soundtouch LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB SOUNDTOUCH_SOURCES
    "${CMAKE_CURRENT_SOURCE_DIR}/soundtouch/src/*.cpp"
)

add_library(sideband_soundtouch SHARED
    ${SOUNDTOUCH_SOURCES}
    soundtouch_jni.cpp
)

target_include_directories(sideband_soundtouch PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/soundtouch/include"
    "${CMAKE_CURRENT_SOURCE_DIR}/soundtouch/src"
)

target_compile_definitions(sideband_soundtouch PRIVATE
    SOUNDTOUCH_FLOAT_SAMPLES=1
    SOUNDTOUCH_DISABLE_X86_OPTIMIZATIONS=1
)

target_compile_options(sideband_soundtouch PRIVATE
    -O2
    -ffast-math
    -Wno-unused-parameter
    -Wno-sign-compare
)

# 16 KB page-size alignment for Android 15+ devices
target_link_options(sideband_soundtouch PRIVATE
    -Wl,-z,max-page-size=16384
)

find_library(log-lib log)
target_link_libraries(sideband_soundtouch ${log-lib})
