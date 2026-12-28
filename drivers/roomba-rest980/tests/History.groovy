// Offline history regression test. No HTTP methods are provided.
def state = [rooms:[hall:[name:'Hall',pmapId:'map',regionId:'0'],
                    office:[name:'Office',pmapId:'map',regionId:'3']]]
def attrs=[:], logs=[], changes=[]
long clock = 1800000000000L
def b=new Binding([state:state, metadata:{}, logEnable:false, infoEnable:false, pollSeconds:60,
    device:[displayName:'test',currentValue:{attrs[it]}], now:{clock},
    location:[timeZone:TimeZone.getTimeZone('UTC')], log:[info:{logs<<it},warn:{logs<<it}],
    sendEvent:{attrs[it.name]=it.value;changes<<it.name},schedule:{a,c->},runIn:{a,c->}])
def d=new GroovyShell(b).parse(new File('drivers/roomba-rest980/roomba-rest980.groovy'))
d.run()
def stats=[nMssnOk:100,nMssnC:10,nMssnF:3]
def m=[cycle:'clean',phase:'run',missionId:'first',mssnStrtTm:clock.intdiv(1000),error:0,notReady:0]
def cmd=[command:'start',initiator:'localApp',time:m.mssnStrtTm-10,pmap_id:'map',
         regions:[[region_id:'0',type:'rid'],[region_id:'3',type:'rid']]]
def snap=[cleanMissionStatus:m,bbmssn:stats,lastCommand:cmd]
def tick={d.handleState([hasError:{false},status:200,json:snap],null)}
state.activeJob=[label:'Morning',regions:['0','3'],mapId:'map',since:clock,counts:[ok:100,cancelled:10,failed:3]]
tick()
assert attrs.successfulMissions==100 && !state.missionHistory
snap.lastCommand=null
m.phase='stop'
tick()
d.initialize()
assert state.observedMission.label=='Morning'
clock+=1800000L
m.phase='charge'
tick()
m.cycle='none'
tick()
assert !state.missionHistory
stats.nMssnOk++
m.notReady=39
tick()
assert attrs.lastMissionMinutes==30 && attrs.lastSuccessfulJob=='Morning'
assert attrs.lastMissionOutcome=='Completed'
def n=changes.size()
tick()
assert changes.size()==n && state.missionHistory.size()==1
d.lastCleaned('hall')
assert attrs.roomLastCleaned=="Hall: ${attrs.lastCompletedAt}"
def success=attrs.lastCompletedAt
d.listMissionHistory()
assert logs.last().contains('Hall, Office')
def finish={id,field ->
    clock+=60000L
    m.missionId=id
    m.mssnStrtTm=clock.intdiv(1000)
    m.phase='run'
    m.cycle='clean'
    tick()
    m.cycle='none'
    m.phase='charge'
    stats[field]++
    tick()
}
finish('second','nMssnC')
assert attrs.lastMissionOutcome=='Canceled'
finish('third','nMssnF')
assert attrs.lastMissionOutcome=='Failed'
assert attrs.lastCompletedAt==success && attrs.lastSuccessfulJob=='Morning'
snap.lastCommand=cmd // stale command cannot be attributed to a new job
21.times { finish("external-${it}".toString(),'nMssnOk') }
assert state.missionHistory.size()==20 && attrs.lastSuccessfulJob=='Cleaning'
d.lastCleaned('office')
assert attrs.roomLastCleaned=="Office: ${success}"
assert attrs.successfulMissions==122 && attrs.canceledMissions==11 && attrs.failedMissions==4
println 'Mission history checks passed'
