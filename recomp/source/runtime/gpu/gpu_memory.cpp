#include "gpu_memory.h"
#include <plume_vulkan.h>

namespace GpuMemory
{
    Totals Reserved(const plume::RenderDevice* device)
    {
        Totals totals;
        const auto vulkan = static_cast<const plume::VulkanDevice*>(device);
        if (vulkan == nullptr || vulkan->allocator == VK_NULL_HANDLE)
            return totals;
        VmaBudget heaps[VK_MAX_MEMORY_HEAPS] = {};
        vmaGetHeapBudgets(vulkan->allocator, heaps);
        for (const auto& heap : heaps)
        {
            totals.reserved += heap.statistics.blockBytes;
            totals.inUse += heap.statistics.allocationBytes;
        }
        return totals;
    }

    void Share::Add(const plume::RenderTexture* texture)
    {
        const auto vulkan = static_cast<const plume::VulkanTexture*>(texture);
        if (vulkan == nullptr || vulkan->allocation == VK_NULL_HANDLE)
            return;
        bytes += vulkan->allocationInfo.size;
        count++;
    }

    void Share::Add(const plume::RenderBuffer* buffer)
    {
        const auto vulkan = static_cast<const plume::VulkanBuffer*>(buffer);
        if (vulkan == nullptr || vulkan->allocation == VK_NULL_HANDLE)
            return;
        bytes += vulkan->allocationInfo.size;
        count++;
    }
}
