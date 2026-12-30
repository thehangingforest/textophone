cmake_minimum_required(VERSION 3.22.1)
project("tinyasr_jni")

# Lib statique Rust fournie par build-rust.sh (copiee dans jniLibs/arm64-v8a/).
# On la declare IMPORTED pour que CMake la lie sans la recompiler.
set(TINYASR_STATIC "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libtinyasr.a")
add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION "${TINYASR_STATIC}")

add_library(tinyasr_jni SHARED tinyasr_jni.c)
target_include_directories(tinyasr_jni PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/include")
target_compile_options(tinyasr_jni PRIVATE -std=c11 -Wall -Wextra -O2)

find_library(log-lib log)
target_link_libraries(tinyasr_jni tinyasr ${log-lib})
