// The game draws for a 16:9 television. Phones are wider (20:9 is usual), so the picture had black bars at the sides.
//
// The game's camera (update function sub_823C2430) multiplies the shape of its render target by a "pixel aspect" that is
// always 1. Giving it the ratio between the screen's shape and 16:9 opens the view at both sides, with everything in its
// right proportions, and the game's own culling follows, because it uses the same camera. The 1280x720 targets stay as
// they are: they hold a wider view and are stretched back to the screen's shape when they are presented.
//
// What the game draws flat over the world (health bar, menus) is stretched with it. Movies are not: while one plays, the
// picture keeps its 16:9 shape, with bars.
//
// Camera fields used: +140 pixel aspect, +144 projection (0 = perspective), +204 / +208 size of the target. Only
// perspective cameras with a 16:9 target are changed (not the shadow maps' ones).
#include <stdafx.h>
#include <gpu/wide_picture.h>
#include <kernel/function.h>

namespace
{
    using Clock = std::chrono::steady_clock;

    constexpr float ORIGINAL = 16.0f / 9.0f;
    constexpr float WIDEST = 2.4f; // past 21:9 the view's edges look bent
    constexpr auto MOVIE_IS_OVER = std::chrono::milliseconds(400); // a slow phone may stop for a moment in the middle of one

    std::atomic<float> g_factor{1.0f};
    std::atomic<Clock::rep> g_lastMovieFrame{0};

    be<float>& Field(uint8_t* base, uint32_t camera, uint32_t offset) { return *reinterpret_cast<be<float>*>(base + camera + offset); }

    bool ShowsTheWorld(uint8_t* base, uint32_t camera)
    {
        const uint32_t projection = *reinterpret_cast<be<uint32_t>*>(base + camera + 144);
        const float width = Field(base, camera, 204), height = Field(base, camera, 208);
        return projection == 0 && Field(base, camera, 140) == 1.0f && height > 0 && std::fabs(width / height - ORIGINAL) < 0.01f;
    }
}

float WidePicture::FactorFor(uint32_t screenWidth, uint32_t screenHeight)
{
    if (screenWidth == 0 || screenHeight == 0)
        return 1.0f;
    const float shape = std::min(float(screenWidth) / float(screenHeight), WIDEST);
    return shape > ORIGINAL * 1.01f ? shape / ORIGINAL : 1.0f;
}

void WidePicture::SetFactor(float factor) { g_factor = factor; }
float WidePicture::Factor() { return g_factor; }
void WidePicture::MovieFrameShown() { g_lastMovieFrame = Clock::now().time_since_epoch().count(); }

bool WidePicture::FillsScreen()
{
    return g_factor != 1.0f && Clock::now().time_since_epoch() - Clock::duration(g_lastMovieFrame) > MOVIE_IS_OVER;
}

PPC_FUNC_IMPL(__imp__sub_823C2430);
PPC_FUNC(sub_823C2430)
{
    const uint32_t camera = ctx.r3.u32;
    const PPCContext before = ctx;
    __imp__sub_823C2430(ctx, base); // works out the target's size
    if (!WidePicture::FillsScreen() || !ShowsTheWorld(base, camera))
        return;
    Field(base, camera, 140) = WidePicture::Factor();
    ctx = before;
    __imp__sub_823C2430(ctx, base);
    Field(base, camera, 140) = 1.0f;
}
