// Unpacks BC1 / BC2 / BC3 (DXT1 / DXT3 / DXT5) blocks to RGBA8, for GPUs that cannot sample BC textures (Mali and
// most phone GPUs). Same rounding as Direct3D's reference: colours are interpolated after expanding to 8 bits.
#pragma once
#include <algorithm>
#include <cstdint>
#include <cstring>

namespace bc_unpack
{
    enum class Kind { BC1, BC2, BC3 };

    inline void Color565(uint32_t v, uint32_t c[3])
    {
        const uint32_t r = v >> 11, g = (v >> 5) & 63, b = v & 31;
        c[0] = (r << 3) | (r >> 2); c[1] = (g << 2) | (g >> 4); c[2] = (b << 3) | (b >> 2);
    }

    inline uint32_t Pack(uint32_t r, uint32_t g, uint32_t b, uint32_t a) { return r | (g << 8) | (b << 16) | (a << 24); }

    // The 8 colour bytes. Only BC1 has the three-colour mode with a transparent fourth entry.
    inline void ColorBlock(const uint8_t* s, bool bc1, uint32_t out[16])
    {
        const uint32_t e0 = s[0] | (s[1] << 8), e1 = s[2] | (s[3] << 8);
        uint32_t a[3], b[3], palette[4];
        Color565(e0, a); Color565(e1, b);
        palette[0] = Pack(a[0], a[1], a[2], 255);
        palette[1] = Pack(b[0], b[1], b[2], 255);
        if (!bc1 || e0 > e1)
        {
            palette[2] = Pack((2 * a[0] + b[0] + 1) / 3, (2 * a[1] + b[1] + 1) / 3, (2 * a[2] + b[2] + 1) / 3, 255);
            palette[3] = Pack((a[0] + 2 * b[0] + 1) / 3, (a[1] + 2 * b[1] + 1) / 3, (a[2] + 2 * b[2] + 1) / 3, 255);
        }
        else
        {
            palette[2] = Pack((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2, 255);
            palette[3] = 0;
        }
        uint32_t bits = s[4] | (s[5] << 8) | (s[6] << 16) | (uint32_t(s[7]) << 24);
        for (uint32_t i = 0; i < 16; i++, bits >>= 2)
            out[i] = palette[bits & 3];
    }

    inline void Block(Kind kind, const uint8_t* s, uint32_t out[16])
    {
        if (kind == Kind::BC1)
            return ColorBlock(s, true, out);
        ColorBlock(s + 8, false, out);
        uint64_t bits;
        memcpy(&bits, s, 8); // little-endian hosts only, like the rest of the runtime
        if (kind == Kind::BC2)
        {
            for (uint32_t i = 0; i < 16; i++, bits >>= 4)
                out[i] = (out[i] & 0xFFFFFF) | (uint32_t(bits & 15) * 17 << 24);
            return;
        }
        const uint32_t a0 = s[0], a1 = s[1];
        uint32_t alpha[8] = { a0, a1 };
        if (a0 > a1)
            for (uint32_t i = 1; i < 7; i++) alpha[i + 1] = ((7 - i) * a0 + i * a1 + 3) / 7;
        else
        {
            for (uint32_t i = 1; i < 5; i++) alpha[i + 1] = ((5 - i) * a0 + i * a1 + 2) / 5;
            alpha[6] = 0; alpha[7] = 255;
        }
        bits >>= 16;
        for (uint32_t i = 0; i < 16; i++, bits >>= 3)
            out[i] = (out[i] & 0xFFFFFF) | (alpha[bits & 7] << 24);
    }

    // width x height pixels; partial blocks at the right and bottom edges are cut off.
    inline void Image(Kind kind, const uint8_t* src, uint32_t srcPitch, uint32_t width, uint32_t height, uint8_t* dst, uint32_t dstPitch)
    {
        const uint32_t blockBytes = kind == Kind::BC1 ? 8 : 16;
        uint32_t px[16];
        for (uint32_t y = 0; y < height; y += 4, src += srcPitch)
        {
            const uint32_t rows = std::min(4u, height - y);
            for (uint32_t x = 0; x < width; x += 4)
            {
                Block(kind, src + size_t(x / 4) * blockBytes, px);
                const uint32_t bytes = std::min(4u, width - x) * 4;
                for (uint32_t r = 0; r < rows; r++)
                    memcpy(dst + size_t(y + r) * dstPitch + size_t(x) * 4, px + r * 4, bytes);
            }
        }
    }
}
