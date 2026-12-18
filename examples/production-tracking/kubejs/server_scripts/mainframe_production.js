const MainframeProduction = Java.loadClass('net.sprocketgames.mainframe.hardware.ProductionTracking')
const MainframeMetric = Java.loadClass('net.sprocketgames.mainframe.hardware.ProductionTracking$Metric')

function mainframeProductionFor(player) {
  const level = player.level()
  const operator = player.getUUID()
  const output = 'minecraft:packed_ice'
  return {
    hasSynthesised: MainframeProduction.hasSynthesised(level, operator, output),
    synthesisedItems: MainframeProduction.count(level, MainframeMetric.SYNTHESISED_ITEMS, operator, null, output),
    manufacturedItems: MainframeProduction.count(level, MainframeMetric.MANUFACTURED_ITEMS, operator, null, null),
    controlChanges: MainframeProduction.count(level, MainframeMetric.CONTROL_CHANGES, operator, null, null),
    automaticallyExported: MainframeProduction.count(level, MainframeMetric.AUTOMATIC_EXPORT_ITEMS, operator, null, null)
  }
}

PlayerEvents.loggedIn(event => {
  console.log(JSON.stringify(mainframeProductionFor(event.player)))
})
