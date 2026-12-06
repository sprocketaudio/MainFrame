### Categories and ordering

- **Automation and the automation editor** (`app.programs`, `app.edit`; `mainframe.help.app.programs`, `mainframe.help.app.edit`) are under MainFrame OS, while node references, Actuator instructions and automation examples are under Automation. This is a reasonable application/reference split, but users searching for all automation material in one category have to cross the boundary. See [category routing](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java#L41).
- **Coolant measurements** (`input.coolant_*`; `mainframe.help.input.coolant_*`) are under Power and cooling, while other computer telemetry is under Automation. Review whether topic grouping or a single measurement reference location is preferable. See [category routing](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java#L41).

### Labels, behaviour and coverage gaps


- **Reference descriptions for 1.21.1 integrations** are conditional, including the Energy Cube example in Item count (`input.item_count`; `mainframe.help.cube.body`). Minecraft 26.1.2 omits Create and Mekanism material, their measurements, and the chemical registry renderer. See the [1.21.1 provider gate](../platform/1.21.1/src/main/java/net/sprocketgames/mainframe/terminal/StationPlatform.java#L14), [26.1.2 provider gate](../platform/26.1.2/src/main/java/net/sprocketgames/mainframe/terminal/StationPlatform.java#L14), and [26.1.2 resource adapter](../platform/26.1.2/src/main/java/net/sprocketgames/mainframe/terminal/NativeResources.java).

### Removed navigation

- `mainframe.help.guide.start`, `mainframe.help.guide.previous`, `mainframe.help.guide.next` and `mainframe.help.related` remain in the [English locale](../common/src/main/resources/assets/mainframe/lang/en_us.json#L759). The current Help renderer does not display them. The general Back label is still used elsewhere and is not a Help navigation control. Explicit integration reading links still appear under **Readings added by this mod**, using `mainframe.help.mod_readings`. See the [Help renderer](../common/src/main/java/net/sprocketgames/mainframe/terminal/StationScreenBase.java#L4965).

### Regenerating the export

Run this in PowerShell from the repository root. The generator uses the compiled Help catalogue and the bundled English locale. The 1.21.1 target has the broadest optional integration classpath for resource names.

~~~powershell
$helpInit = (Resolve-Path tools/help-export.init.gradle).Path
& ./tools/build-local.ps1 -Target 1.21.1 '-I' $helpInit exportHelp checkHelpCatalogue
& ./tools/build-local.ps1 -Target 26.1.2 '-I' $helpInit validateHelpExport checkHelpCatalogue
~~~

`exportHelp` writes this file and checks its article IDs, wording and section order. `validateHelpExport` checks the existing file against the selected target without replacing it. Both commands use Gradle's Java toolchain for that target and run without launching Minecraft. The export uses the actual catalogue and diagrams. If the display rules in the Help renderer change, review the presentation mapping in [HelpExport.java](../tools/HelpExport.java).
