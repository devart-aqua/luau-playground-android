cmake_minimum_required(VERSION 3.22)
project(luau_playground_tests LANGUAGES C CXX)

enable_testing()

set(LUAU_BUILD_CLI OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_WEB OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/../third_party/luau
        ${CMAKE_CURRENT_BINARY_DIR}/luau)

add_library(playground_engine STATIC
        ../app/src/main/cpp/luau_engine.cpp)
target_compile_features(playground_engine PUBLIC cxx_std_17)
target_include_directories(playground_engine PUBLIC
        ../app/src/main/cpp
        ../third_party/luau/VM/include
        ../third_party/luau/Compiler/include)
target_link_libraries(playground_engine PUBLIC Luau.Compiler Luau.VM)

add_executable(playground_engine_test engine_test.cpp)
target_link_libraries(playground_engine_test PRIVATE playground_engine)
add_test(NAME playground_engine_test COMMAND playground_engine_test)
