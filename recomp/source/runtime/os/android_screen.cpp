#include <stdafx.h>
#include <os/android_screen.h>
#include <os/logger.h>

#ifdef __ANDROID__
#include <android/native_window_jni.h>
#include <jni.h>

namespace Screen
{
    using Clock = std::chrono::steady_clock;

    static std::mutex s_mutex;
    static std::condition_variable s_changed;
    static ANativeWindow* s_window = nullptr; // what Android shows now; null while there is none
    static std::atomic<bool> s_lost = false;
    static bool s_released = false;           // the render thread let go of the lost screen
    static std::atomic<uint64_t> s_stoppedAt = 0; // GameTicks() while the game stands still, else 0
    static std::atomic<uint64_t> s_ticksAway = 0;

    bool Lost()
    {
        return s_lost.load(std::memory_order_relaxed);
    }

    uint64_t GameTicks()
    {
        // Again if the game stopped or went on in between: the three values must belong together.
        for (;;)
        {
            const uint64_t away = s_ticksAway.load();
            const uint64_t stoppedAt = s_stoppedAt.load();
            const uint64_t now = SDL_GetPerformanceCounter();
            if (stoppedAt == s_stoppedAt.load() && away == s_ticksAway.load())
                return stoppedAt != 0 ? stoppedAt : now - away;
        }
    }

    ANativeWindow* WaitForNew()
    {
        const auto start = Clock::now();
        // A little ahead: another thread may be reading the clock right now, and it must never go back.
        const uint64_t stoppedAt = GameTicks() + SDL_GetPerformanceFrequency() / 1000;
        std::unique_lock lock(s_mutex);
        s_stoppedAt = stoppedAt;
        s_released = true;
        s_changed.notify_all();
        s_changed.wait(lock, [] { return s_window != nullptr; });
        s_lost = false;
        s_released = false;
        s_ticksAway = SDL_GetPerformanceCounter() - stoppedAt;
        s_stoppedAt = 0;
        LOGFN("[screen] back after {:.1f} s", std::chrono::duration<double>(Clock::now() - start).count());
        return s_window;
    }

    static void Set(ANativeWindow* window)
    {
        std::lock_guard lock(s_mutex);
        if (s_window != nullptr)
            ANativeWindow_release(s_window);
        s_window = window;
        s_changed.notify_all();
    }

    static void TakeAway()
    {
        Set(nullptr);
        s_lost = true;
        // Android removes the screen when this returns: give the render thread the time to finish its frame.
        std::unique_lock lock(s_mutex);
        s_changed.wait_for(lock, std::chrono::seconds(1), [] { return s_released; });
    }
}

// GameActivity's surface callbacks (Android's main thread)
extern "C" JNIEXPORT void JNICALL Java_com_fsrecomp_forgottensands_GameActivity_nativeScreenReady(JNIEnv* env, jclass, jobject surface)
{
    Screen::Set(ANativeWindow_fromSurface(env, surface));
}

extern "C" JNIEXPORT void JNICALL Java_com_fsrecomp_forgottensands_GameActivity_nativeScreenLost(JNIEnv*, jclass)
{
    Screen::TakeAway();
}
#endif
