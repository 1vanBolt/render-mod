# RenderCore 0.17.5-dev

- Replaces the cube, graphics pipeline, render pass, framebuffer and depth attachment in the native probe with a direct swapchain clear using `vkCmdClearColorImage`.
- Uses a high-contrast cyan clear (`0, 1, 1, 1`) so actual swapchain pixel output is unmistakable.
- Checks and logs `VK_IMAGE_USAGE_TRANSFER_DST_BIT` support before creating the swapchain.
- Records explicit image layout transitions: `UNDEFINED -> TRANSFER_DST_OPTIMAL -> PRESENT_SRC_KHR`.
- Uses `VK_PIPELINE_STAGE_TRANSFER_BIT` for the acquire-semaphore wait stage.
- Removes Shaderc runtime loading from this diagnostic path because this milestone intentionally has no shaders.
- Keeps the 0.17.4 dedicated presentation thread, one-second acquire timeout, FIFO mode and queue-drain behavior unchanged to isolate pixel output from the previous WSI synchronization setup.

This remains a standalone Vulkan window diagnostic. It does not render Minecraft geometry, GUI or input. Full Gradle compilation and target-runtime verification must be performed on the user's Windows/NeoForge environment.
