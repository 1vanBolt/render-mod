# RenderCore 0.17.6-dev

- Keeps the direct cyan `vkCmdClearColorImage` test, still without render pass, pipeline, shader, depth or geometry.
- Requests both `VK_IMAGE_USAGE_TRANSFER_DST_BIT` and `VK_IMAGE_USAGE_TRANSFER_SRC_BIT`, and checks that the surface supports both.
- Adds a 4-byte host-visible/coherent readback buffer. The command buffer copies the swapchain image's center pixel to this buffer after clearing and before transitioning the image to `PRESENT_SRC_KHR`.
- After the first queue drain, maps the buffer and logs the raw BGRA bytes plus `cyanVerified`.
- The readback distinguishes whether the GPU wrote the expected pixel from whether the window system visibly presents it. It does not by itself fix WSI presentation or the repeated `VK_TIMEOUT` after two images.
- Keeps the acquire/present synchronization behavior unchanged to avoid mixing the pixel-output diagnostic with a synchronization rewrite.

This remains a standalone Vulkan window diagnostic. It does not render Minecraft geometry, GUI or input. Full Gradle compilation and target-runtime verification must be performed on the user's Windows/NeoForge environment.
