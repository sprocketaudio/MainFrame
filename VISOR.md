# Optical Visors and biological profiles

To customise what a visor records, override `data/mainframe/visor/settings.json` in your datapack.

| Field | Default | Accepted range |
| --- | --- | --- |
| `motion_range` | 16 | 2 to 32 blocks |
| `motion_interval` | 10 | 5 to 100 ticks |
| `detect_players` | false | true or false |

Leave `detect_players` off to keep other players out of Motion Tracking. Enabling it allows the visor to mark nearby moving players who are visible to the wearer. Spectators are excluded.

## Acquiring profiles

Use the existing organism file in `data/mainframe/biology/organisms/` as a starting point. For example, to let players acquire a cow profile only by milking a cow, copy `cow.json` into the same location in your pack and add the following property alongside `entity`.

```json
"acquisition": ["milk"]
```

The array lists alternative ways to acquire the profile. Blocks default to `harvest`, and creatures default to `defeat`. Cows, mooshrooms and goats also accept `milk`, and sheep accept `shear`. The Wither and Ender Dragon also accept `assist`, which includes nearby players who helped damage the boss within the previous two minutes.

For a crop, set `mature` to true if the plant uses Minecraft's standard crop growth stages. A player who breaks an immature crop will have to wait for a fully grown plant to acquire the profile. MainFrame records placements of other supported plants in the chunk so that putting a specimen down and breaking it again does not grant its profile.

To require earlier research, add `requires_profile` with the full identifier of another organism, for example `"mainframe:organism/wheat"`. Avoid making profiles depend on each other in a cycle. You can exclude an organism with `excluded` or keep its products out of JEI and the catalogue until discovery with `hide_until_scanned`.

A player needs Biological Analysis running on a charged visor to acquire a new profile. The visor deducts `scan_fe` once for the discovery, in addition to the application's normal power use. Keep `scan_ticks` in existing files for compatibility with the organism format. Research is awarded on the qualifying action.

## Visor controls and field records

Press the **Open visor** key and tick **Enabled** beside the applications you want to run. Where a HUD box appears, clear it to hide the overlay while the application keeps running. Use the settings button beside an application to choose what it shows. Click the arrow beside Navigation to open your waypoints or the one beside Biological Analysis or Threat Analysis to review your records. The arrows for 3D Cartography and Geological Survey appear when you enable those applications. You can also use **Open 3D Cartography** to go straight to the map.

Open Waypoints beside Navigation and choose Add waypoint to save your current location. Enter a name, pick an icon and colour, then choose Save. For a quick marker, assign a key to Add waypoint here in Minecraft's Controls. Pressing it saves your coordinates as the name, which you can change with the pencil beside the waypoint.

Use the checkbox beside a waypoint to show or hide it. Choose Navigate to follow a visible waypoint in your dimension, then choose Cancel navigation when you want to stop. The visor marks places where you died with a skull.

In Navigation settings, enable Breadcrumb trail to see glowing dots along your last 256 blocks of travel. Follow the chevrons back the way you came. You can also choose which markers, directions and local readings appear on your visor.

In Machine Diagnostics, choose the cable types to trace. Set Network scope to Nearest to follow one connected network or All to see every nearby network. Aim at a particular endpoint to start there. A moving highlight indicates an attached machine is processing work, and a red line marks a disconnected machine.

Keep your crosshair on a creature for two seconds to check its health, armour and abilities before you fight. If you lose sight of it, aim again. Two creatures of the same kind can have different abilities, so scan the one you're about to face.

Click the arrow beside Threat Analysis to review your records. You'll only see drops you've observed so far.

With Structural Analysis running, you can see the outlines of hidden doors and redstone components through walls within eight blocks. Motion Tracking warns you about approaching enemies and incoming projectiles, including shots from outside your view.

Trajectory Prediction shows the path and likely impact point of your own shot when you aim a ranged weapon or hold a throwable item. Use each application's settings to choose which effects you see, or clear Enabled to switch it off.

## Extending observations and prediction

Java integrations can call Visors.registerObservation(entityType, creature -> detail) to add observed traits to later encounters in Threat Analysis. Return a short description of traits the player can observe. Client integrations can call Overlay.registerProjectile(item, new Overlay.Flight(speed, gravity, pitch, water)) with launch speed in blocks per tick, downward acceleration, pitch offset in degrees and the velocity multiplier applied in water. The preview stops at the first collision or the edge of loaded terrain.
