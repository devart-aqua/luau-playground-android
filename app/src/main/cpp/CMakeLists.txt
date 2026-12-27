cmake_minimum_required(VERSION 3.22.1)
project(luau_playground LANGUAGES C CXX)

set(LUAU_BUILD_CLI OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_WEB OFF CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/luau
        ${CMAKE_CURRENT_BINARY_DIR}/luau)

add_library(luau_native SHARED luau_engine.cpp jni-bridge.cpp)
target_compile_features(luau_native PRIVATE cxx_std_17)
target_link_libraries(luau_native PRIVATE Luau.Compiler Luau.VM log)
