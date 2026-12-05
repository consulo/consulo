cmake_minimum_required(VERSION 3.16)
project(MacRestarter C OBJC)

if (NOT APPLE)
    message(FATAL_ERROR "macOS only.")
endif ()

if(TARGET_X64)
  set(FILE_NAME "restarter64")
    set(CMAKE_OSX_ARCHITECTURES "x86_64")
elseif(TARGET_ARM64)
  set(FILE_NAME "restarter-aarch64")
  set(CMAKE_OSX_ARCHITECTURES "arm64")
else()
    message(FATAL_ERROR "Unsupported platform")
endif()

set(CMAKE_C_STANDARD 11)
set(CMAKE_OSX_DEPLOYMENT_TARGET 10.12)

add_compile_options("-fmodules" "-fobjc-arc" "-flto=full" "-Wall" "-Wextra" "-Wpedantic" "-Wno-newline-eof")

add_executable(${FILE_NAME} restarter.m)
