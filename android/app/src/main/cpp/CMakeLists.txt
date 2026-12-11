cmake_minimum_required(VERSION 3.22.1)
project(hlew C)

set(CMAKE_C_STANDARD 99)
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -Wall")

option(USE_REAL_CORE "Link the real emulator core from ../../core" ON)

set(CORE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../../core)
file(GLOB CORE_SOURCES CONFIGURE_DEPENDS ${CORE_DIR}/*.c)
include_directories(${CORE_DIR})

add_library(hlew SHARED bridge.c)

if(USE_REAL_CORE AND CORE_SOURCES)
    message(STATUS "HLEWind: linking real core: ${CORE_SOURCES}")
    target_sources(hlew PRIVATE ${CORE_SOURCES})
else()
    message(STATUS "HLEWind: linking stub core")
    target_sources(hlew PRIVATE core_stub.c)
    target_compile_definitions(hlew PRIVATE HLEW_STUB_BUILD=1)
endif()

find_library(log-lib log)
target_link_libraries(hlew ${log-lib})
