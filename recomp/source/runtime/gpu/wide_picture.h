#pragma once
// The picture on screens wider than 16:9 (phones): see wide_picture.cpp.
#include <cstdint>

namespace WidePicture
{
    /// How much wider than 16:9 the world is drawn on a screen of this size. 1 = the original shape.
    float FactorFor(uint32_t screenWidth, uint32_t screenHeight);
    void SetFactor(float factor);
    float Factor();
    /// A movie put a new frame on the screen. Movies only exist in 16:9.
    void MovieFrameShown();
    /// true: the picture is the world, drawn for the whole screen. false: a movie, shown in its own shape.
    bool FillsScreen();
}
