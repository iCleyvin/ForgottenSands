// How much memory the graphics driver has given us, for the log.
#pragma once
#include <cstdint>

namespace plume { struct RenderBuffer; struct RenderDevice; struct RenderTexture; }

namespace GpuMemory
{
    struct Totals { uint64_t reserved = 0, inUse = 0; };

    // Everything the device has allocated, whatever it is for.
    Totals Reserved(const plume::RenderDevice* device);

    struct Share
    {
        uint64_t bytes = 0;
        uint32_t count = 0;
        void Add(const plume::RenderTexture* texture);
        void Add(const plume::RenderBuffer* buffer);
    };
}
