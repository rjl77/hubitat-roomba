// Offline File Manager and Hubitat state simulation. No network or filesystem writes.
import groovy.json.JsonOutput
import groovy.json.JsonSlurperClassic

def files = [:], events = [:]
def state = [smartMap:[pmapId:'floor', userPmapvId:'version'], reportedMaps:[floor:'different'],
             rooms:[:], favorites:[:], failCount:2]
def binding = new Binding([metadata:{},state:state, device:[id:42,currentValue:{events[it]}],
    now:{12345678L}, infoEnable:true, log:[warn:{},info:{}], sendEvent:{events[it.name]=it.value},
    uploadHubFile:{name, bytes -> files[name]=bytes}, downloadHubFile:{files[it]},
    parseJson:{new JsonSlurperClassic().parseText(it)}, restIP:'private.example'])
def d = new GroovyShell(binding).parse(new File('drivers/roomba-rest980/roomba-rest980.groovy'))
d.run()
d.addRoom('Hall','0')
d.addRoom('Caf\u00e9','4')
d.createFavorite('Morning','Caf\u00e9, Hall')
d.assignFavoriteButton(2,'Morning')
state.waitingJobs = [[label:'Do not restore']]
d.exportConfiguration()
def name = 'roomba-42-12345678.json'
assert events.configurationStatus == "Exported ${name}"
String json = new String(files[name],'UTF-8')
assert !json.contains('private.example') && !json.contains('Do not restore')
def parse = { new JsonSlurperClassic().parseText(json) }
def expected = parse()
assert expected.keySet().sort()==['favoriteButtons','favorites','rooms','schemaVersion','smartMap']
d.importConfiguration(name)
assert events.configurationStatus.contains('blocked')
state.waitingJobs=[]
d.deleteFavorite('Morning')
d.deleteRoom('Hall')
d.validateConfiguration(name)
assert events.configurationStatus.startsWith('Valid:') && !state.favorites && state.rooms.size()==1
d.importConfiguration(name)
assert events.configurationStatus.startsWith('Restored')
assert state.rooms==expected.rooms && state.favorites==expected.favorites
assert state.favoriteButtons==['2':'morning'] && state.favorites.morning.mission.regions*.region_id==['4','0']
assert state.failCount==2 && state.reportedMaps.floor=='different'
assert events.availableFavorites=='Morning' && events.availableRooms=='Caf\u00e9, Hall'
def before = JsonOutput.toJson(state)
def invalid = [
    { it.schemaVersion=2 }, { it.remove('rooms') }, { it.credentials='forbidden' },
    { it.rooms.hall.regionId='4' }, { it.rooms.hall.type='zid' },
    { it.favoriteButtons['2']='missing' }, { it.favoriteButtons['13']='morning' },
    { it.favorites.morning.mission.regions=[] }, { it.favorites.morning.mission.time=1 },
    { it.favorites.morning.mission.regions[0].region_id='0' },
    { it.favorites.morning.mission.pmap_id='other' }, { it.smartMap.userPmapvId='' },
    { it.favorites.morning.labels[0]='<script>' }
]
invalid.each { change ->
    def copy=parse()
    change(copy)
    d.importConfiguration(JsonOutput.toJson(copy))
    assert !events.configurationStatus.startsWith('Restored')
    assert JsonOutput.toJson(state)==before
}
['../file.json','roomba-1-2.json','{bad}',json.substring(0,json.size()-1)].each {
    d.importConfiguration(it)
    assert !events.configurationStatus.startsWith('Restored') && JsonOutput.toJson(state)==before
}
state.rooms=[:]
state.favorites=[:]
state.smartMap=null
state.favoriteButtons=[:]
d.importConfiguration(json)
assert state.smartMap==expected.smartMap && state.favorites==expected.favorites
assert state.rooms==expected.rooms && state.favoriteButtons==expected.favoriteButtons
println 'Configuration checks passed'
