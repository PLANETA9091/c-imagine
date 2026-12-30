# Private stock-client proof (2026-12-30)
This source-only candidate is separate from the owner server and does not
constitute deployment or universal coverage.

On actual Minecraft 26.3 / RTX 4050 at 720x405, the shared-face candidate
preserved all four settled RGB images from the previous elected renderer
(blank initial, placed, copied, mined), and each of five camera-angle pairs
with optional anchor election disabled/enabled was pixel-identical.

The source commit is published after physical removal when the ordinary
Player.breakBlock call returns and the actual block is AIR. Diagnostics
are copied and queued off the gameplay thread. Capturing evidence in RAM
avoids benchmark disk-write stalls.

Measured physical input to first matching screen: blank placement 306 ms,
material copy 85 ms, mining 191 ms. The corresponding send-to-matching
screen intervals were 78, 20 and 45 ms. Target publish times were 8.50,
2.76 and 0.74 ms. These are isolated samples, not a universal latency or
low-end FPS claim. Native source gameplay and physical carrier costs
remain separate from the shader.

No resource pack, original game asset bytes, local authentication data,
world, or screenshots are included here.
