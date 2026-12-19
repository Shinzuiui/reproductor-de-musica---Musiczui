cmake_minimum_required(VERSION 3.22.1)

project("musiczui-native")

# Estándar C++14 (Rubber Band utiliza C++14 de forma nativa)
set(CMAKE_CXX_STANDARD 14)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# Optimización extrema de velocidad para cálculos de audio pesado
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -O3 -ffast-math")

# Rutas de inclusión para Rubber Band y FFTConvolver
include_directories(
        rubberband-src
        rubberband-src/rubberband
        rubberband-src/src
        rubberband-src/single
        fftconvolver
)

# Compilamos la unidad unificada de Rubber Band, FFTConvolver (MIT) y nuestro puente JNI
add_library(
        rubberband-lib
        SHARED
        rubberband-jni.cpp
        rubberband-src/single/RubberBandSingle.cpp
        fftconvolver/AudioFFT.cpp
        fftconvolver/FFTConvolver.cpp
        fftconvolver/Utilities.cpp
)

find_library(log-lib log)

target_compile_options(rubberband-lib PRIVATE
        -O3
        -ftree-vectorize
        -funroll-loops
        -fvisibility=hidden
)

target_link_libraries(
        rubberband-lib
        ${log-lib}
)