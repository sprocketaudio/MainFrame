# Cartography

With 3D Cartography running, your visor maps the surface around you in every direction, even beyond a hill. Underground, explore each passage to record what the visor can see. The visor keeps recording if you hide its small map. When you return, dock the visor and select Backup in the Software Expansion Bay. Open Cartography on the computer. The computer stores your records against your Disk Platter Bank, so move that bank if you want to keep using the archive on another computer.

## Exploring a recording

| Control | What it does |
| --- | --- |
| Left drag | Rotate the map around its centre. |
| Right drag | Move the centre across the landscape. |
| Scroll | Zoom in or out. |
| Player | Return to the player in the current dimension. |
| Dimension | Cycle through recorded dimensions. |
| Surface / Underground | Switch between the full scene and the ground up to two blocks above the centre. |
| Vertical slider | Drag down to hide the upper layers of the recording. Drag back to the top to clear the cutaway. |
| Down / up | Move the cutaway by two blocks. |
| Terrain | Cycle through overlays, including the recorded trail. |
| Inspect | Cycle through the available tools. Select a recorded block to use the current tool. |
| Waypoints | Select a block and choose Add waypoint to save its coordinates. You can also name a location using Navigation on your visor. |

The Trail overlay shows where you have been. To find a way across surveyed ground, select Route and click a destination or waypoint. Navigation guides you along the shortest known walkable path, including steps up and down. You can cross terrain you have never walked on. For a long route, pan along the area to load any missing sections before choosing your destination. If a passage has changed, visit it again to refresh the survey.

Choose Measure and click two blocks for the straight-line distance. Area counts the rectangle between two corners on the ground. Volume counts the whole box. Both include the corner blocks, so two corners at the same height give a box one block high.

The Changes overlay highlights blocks whose recorded material changed. Hover over a changed block to see its previous material. The Network overlay highlights recorded MainFrame blocks and can show local cable traces when Machine Diagnostics is active. Choose Share to offer all recorded dimensions to the selected online teammate. They can accept the offer in Cartography on their visor. Each player has a separate archive even when using the same Disk Platter Bank.

## Wireless updates

Dock your visor and select Backup in the Software Expansion Bay first. Keep 3D Cartography running on the visor and open the same computer through a paired Wireless Terminal with a working signal. Select Upload maps in Cartography to send observations from the equipped visor. You can only upload to a computer where you've already backed up your visor. To restore a backup onto another visor, put it in the dock.

Wait for the map transfer completion message before relying on the backup. Transfers run on an archive worker in short batches while exploration continues. If you record more terrain during a transfer, back up again to include any regions visited after their batch was processed.

## Geological Survey

Open Geological Survey on the visor, choose an ore from the dropdown and press **Scan**. The visor searches loaded terrain within 32 blocks by default, including buried deposits. Stay nearby while it scans. The result shows the nearest group, its coordinates and the estimated number of connected ore blocks. Each scan costs visor energy.

Use **Run Geological Survey** to repeat the scan or open the ore picker if you haven't chosen an ore in this dimension yet.

Geological Survey works on its own. With 3D Cartography also running, you can use the Geological Survey tool on the map and revisit deposits on the Deposits layer. Both windows share your ore selection, results and cooldown. Scanning updates deposit markers without revealing unexplored caves.

## Modpack settings

Override `data/mainframe/cartography/settings.json` in a datapack. Use the same path and namespace. Keep the complete file when overriding it.

| Field | Default | Meaning |
| --- | --- | --- |
| `rays` | 96 | Underground rays per active visor per tick, with a range of 1 to 96. |
| `range` | 36 | Surface radius and underground sight distance in blocks, with a range of 4 to 64. |
| `radius` | 3 | Number of 16-block regions on either side of the centre on each axis, with a range of 1 to 3. One extra region below covers valleys. |
| `surveyRadius` | 32 | Search radius in blocks, with a range of 2 to 64. |
| `surveyInterval` | 200 | Minimum ticks between surveys, at least 40. |
| `surveyCost` | 2400 | FE consumed per scan, with a range of 1 to 400,000. |
| `sharing` | true | Allow explicit copies to online teammates with an active visor. |
| `materials` | Vanilla ores | Map from a material name to an array of exact block registry IDs. Only listed blocks qualify. |
| `exclude` | [] | Block registry IDs to exclude even if listed in a survey group. |
| `requires` | {} | Map from a material name to an additional running visor application ID required for the scan. |

For example, a pack could add `"Silver": ["example:silver_ore", "example:deepslate_silver_ore"]` to `materials`, then add `"Silver": "cartography"` to `requires`. Use the same material name in both places. To hide a progression-sensitive resource entirely, omit it from the material list.

## Server administration

Include the world's `data/mainframe-atlas` directory in backups. The server keeps compressed regional files under separate player, device, library and dimension identifiers. Each player's map archive has a 64 MB reservation on the platter. If the archive fills up, keep the original visor and back up to another bank. A restore merges the saved observations into a replacement visor. The device retains local records when you restore older information.

On the surface the server reads heightmaps from loaded chunks in all directions, starting near the player. It checks newly reached columns first and revisits older ones in batches. Underground the server traces from the player's eyes through loaded blocks and stops at the first non-air block, including glass and liquids. Only approved observations and visited positions enter the recording. The viewport reads recorded regions without loading their world chunks. The server stores one previous material per observed cell. The server sends up to six queued map packets per player per tick. A batch can exceed 32 KiB only when it consists of a single larger packet. The client keeps a bounded cache and renders a local view. Large maps can take several seconds to fill in after moving the centre.
