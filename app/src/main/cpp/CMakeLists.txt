cmake_minimum_required(VERSION 3.22.1)
project("parakeet_jni" LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(litert SHARED IMPORTED)
set_target_properties(litert PROPERTIES
    IMPORTED_LOCATION "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libLiteRt.so"
)

add_library(parakeet_jni SHARED
    native-lib.cpp
    official/parakeet_asr_engine.cpp
)

target_include_directories(parakeet_jni PRIVATE
    "${CMAKE_SOURCE_DIR}/litert_cc_sdk"
    "${CMAKE_SOURCE_DIR}/official"
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(parakeet_jni
    litert
    ${android-lib}
    ${log-lib}
)
