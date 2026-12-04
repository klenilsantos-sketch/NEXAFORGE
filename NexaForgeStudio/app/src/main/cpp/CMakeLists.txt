cmake_minimum_required(VERSION 3.22.1)
project("nexaforge_native" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    nexaforge_native
    SHARED
    nexaforge_jni.cpp
    image_backend/PromptProcessor.hpp
)

target_include_directories(
    nexaforge_native
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

find_library(
    log-lib
    log
)

target_link_libraries(
    nexaforge_native
    ${log-lib}
)
