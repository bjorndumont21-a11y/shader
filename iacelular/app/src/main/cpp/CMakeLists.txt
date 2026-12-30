cmake_minimum_required(VERSION 3.22.1)
project(qwen_bridge LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# llama.cpp e clonado nesta pasta pelo workflow (veja .github/workflows/iacelular.yml)
add_subdirectory(llama.cpp ${CMAKE_BINARY_DIR}/llama_build)

add_library(qwen_bridge SHARED native-lib.cpp)
target_include_directories(qwen_bridge PRIVATE llama.cpp/include llama.cpp/ggml/include)
target_link_libraries(qwen_bridge llama ggml android log)
