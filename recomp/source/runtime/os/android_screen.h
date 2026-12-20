#pragma once

// The screen the game draws on. Android takes it away while the player is in another app or the phone is locked, and gives
// a new one when they come back. Meanwhile the game stands still, and its clock with it (SDL pauses the sound).
#ifdef __ANDROID__
#include <cstdint>

struct ANativeWindow;

namespace Screen
{
    // True from the moment Android takes the screen away until WaitForNew() has returned another one.
    bool Lost();
    // For the render thread, once it no longer uses the old screen: stops the game until there is a new one.
    ANativeWindow* WaitForNew();
    // SDL_GetPerformanceCounter() without the time the game stood still.
    uint64_t GameTicks();
}
#endif
