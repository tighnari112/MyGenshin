cmake_minimum_required(VERSION 3.22.1)
project(mygenshin_ptc LANGUAGES C CXX)

add_library(quickjs_ng STATIC
    jni_utf.c
    quickjs/quickjs.c
    quickjs/dtoa.c
    quickjs/libregexp.c
    quickjs/libunicode.c
)

target_include_directories(quickjs_ng PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/quickjs
)

target_compile_definitions(quickjs_ng PRIVATE
    CONFIG_VERSION="0.19.0"
    _GNU_SOURCE
)

target_compile_options(quickjs_ng PRIVATE
    -std=c11
    -O2
    -Wno-unused-parameter
    -Wno-sign-compare
    -Wno-missing-field-initializers
    -funsigned-char
)

add_library(mygenshin_ptc SHARED
    ptc_jni.cpp
    ui_runtime_jni.cpp
)

target_include_directories(mygenshin_ptc PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/quickjs
)

target_compile_options(mygenshin_ptc PRIVATE
    -std=c++17
    -O2
)

target_link_libraries(mygenshin_ptc
    quickjs_ng
    m
    log
)
