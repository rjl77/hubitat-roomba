// Run from repository root with groovy drivers/roomba-rest980/tests/RoomJobs.groovy. All HTTP calls are simulated.
def events=[:], requests=[], calls=[]
def b = new Binding([state:[:], restIP:'test', restPort:3000, pollSeconds:60, infoEnable:true, logEnable:false,
  metadata:{}, device:[displayName:'test', currentValue:{events[it]}],
  sendEvent:{events[it.name]=it.value; calls<<it.name}, log:[warn:{println it},info:{println it}],
  asynchttpGet:{Object... args->requests<<args}, runIn:{a,c->}, schedule:{a,c->}, now:{1000000L}])
def d=new GroovyShell(b).parse(new File('drivers/roomba-rest980/roomba-rest980.groovy'))
d.run()
d.initialize()
def s=b.state
def cmd=[command:'start',initiator:'rmtApp',time:100,ordered:1,pmap_id:'map',user_pmapv_id:'older',regions:(0..9).collect{[region_id:it.toString(),type:'rid']}]
def snap=[cleanMissionStatus:[phase:'run',cycle:'clean',mssnStrtTm:119],lastCommand:cmd,pmaps:[[map:'newer']]]
def response=[json:snap,status:200,hasError:{false}]
def capture={d.captureRooms((0..9).collect{'Room '+it}.join(','));d.handleCapture(response,requests.last()[2])}
assert events.mapStatus=='unconfigured'
d.addRoom('X','2')
assert !s.rooms
d.captureRooms('A,a')
d.captureRooms('A,')
assert !requests
capture()
assert s.rooms.size()==10 && s.rooms['room 0'].regionId=='0'
assert s.smartMap.userPmapvId=='older' && s.reportedMaps.map=='newer'
def before=calls.size()
d.initialize()
assert calls.size()==before
d.addRoom(' room 0 ','15')
d.addRoom('X','15')
assert s.rooms.size()==10 && s.rooms['room 0'].regionId=='15'
d.captureMap()
def pending=requests.last()[2]
d.deleteRoom('ROOM 0')
d.handleCapture(response,pending)
assert s.rooms.size()==9
snap.lastCommand=null
capture()
snap.lastCommand=cmd
cmd.regions[0].type='zid'
capture()
cmd.regions[0].type='rid'
cmd.time=999
capture()
cmd.time=100
cmd.ordered=0
capture()
assert s.rooms.size()==9
d.captureMap()
d.handleCapture(response,requests.last()[2])
d.listRooms()
d.showMap()
s.failCount=3
s.lastTryMs=999999L
before=requests.size()
d.poll()
assert requests.size()==before
d.handleState(response,null)
assert s.failCount==0 && events.cleanStatus=='cleaning'
before=calls.size()
d.handleState(response,null)
assert calls.size()==before
println 'Checks passed'
def posts=[]
b.setVariable('settings',[busyMode:'Ignore'])
def idle=[phase:'charge',cycle:'none',error:0,notReady:0]
def stats=[nMssnOk:1,nMssnF:0,nMssnC:0]
def check={ m=idle ->
    assert requests.last()[0]=='handleJobCheck'
    d.handleJobCheck([status:200,hasError:{false},json:[cleanMissionStatus:m,bbmssn:stats]],requests.last()[2])
}
def pollState={ m -> d.handleState([status:200,hasError:{false},json:[cleanMissionStatus:m,bbmssn:stats]],null) }
b.setVariable('asynchttpPost',{Object... a-> posts << a})
d.createFavorite('Clean Master Areas','Room 2, ROOM 1')
d.createFavorite('Clean Master Areas','Room 1,Room 1')
d.initialize()
assert events.availableFavorites=='Clean Master Areas'
d.listFavorites()
d.deleteRoom('Room 2')
d.cleanRoom('Room 1,Room 3')
d.cleanRooms('Room 1,')
d.cleanRooms('Room 1,Missing')
d.cleanRooms('Room 1,Room 1')
d.cleanRooms('')
d.runFavorite('missing')
assert !posts
d.runFavorite(' clean master areas ')
check()
assert posts.size()==1
assert posts[0][1].body==[ordered:1,pmap_id:'map',user_pmapv_id:'older',regions:[[region_id:'2',type:'rid'],[region_id:'1',type:'rid']]]
assert posts[0][1].path=='/api/local/action/cleanRoom'
d.cleanRoom('Room 3')
assert posts.size()==1
d.handleJob(response,posts.last()[2])
assert events.lastJobResult=='Submitted: Clean Master Areas'
stats.nMssnOk++
pollState(idle)
d.cleanRoom('Room 3')
check()
assert posts.last()[1].body.regions*.region_id==['3']
d.handleJob([hasError:{true}],posts.last()[2])
assert events.lastJobResult.contains('unconfirmed')
d.cleanRooms('Room 5, Room 3')
check()
assert posts.last()[1].body.regions*.region_id==['5','3']
d.handleJob(response,posts.last()[2])
s.smartMap.userPmapvId='changed'
d.runFavorite('Clean Master Areas')
s.reportedMaps=[other:'newer']
d.cleanRoom('Room 1')
assert posts.size()==3
d.deleteFavorite('Clean Master Areas')
assert !s.favorites
println 'Job checks passed'
s.reportedMaps = [map:'newer']
d.createFavorite('Example','Room 5, Room 3')
d.assignFavoriteButton(1,'example')
d.initialize()
d.push('1')
check()
assert posts.size()==4 && posts.last()[1].body.regions*.region_id==['5','3']
d.handleJob(response,posts.last()[2])
d.deleteFavorite('example')
d.push(1)
d.push(8)
assert posts.size()==4 && !s.favoriteButtons
def controls=[]
b.setVariable('httpGet',{params, callback -> controls << params.path})
[9,10,11,12].each { d.push(it) }
assert controls==['pause','resume','stop','dock'].collect{'/api/local/action/'+it}
println 'Button checks passed'
b.settings.busyMode='Queue'
def active=idle+[phase:'run',cycle:'clean',missionId:'m1']
d.cleanRoom('Room 1')
d.cleanRoom('Room 3')
check()
assert posts.size()==5 && events.jobsRemaining==1
d.handleJob(response,posts.last()[2])
pollState(active)
['stop','hmMidMsn','charge','hmPostMsn'].each { pollState(active+[phase:it]) }
assert !s.checkToken && events.nextJob=='Room 3'
stats.nMssnOk++
pollState(idle+[notReady:39])
assert !s.checkToken && events.nextJob=='Room 3'
pollState(idle)
assert s.checkToken
check()
assert posts.size()==6 && posts.last()[1].body.regions*.region_id==['3']
d.handleJob(response,posts.last()[2])
d.cleanRoom('Room 5')
stats.nMssnC++
pollState(idle)
assert !s.activeJob && !s.waitingJobs && !s.checkToken
d.cleanRoom('Room 5')
check(active)
assert events.jobsRemaining==1
d.push(13)
assert !s.waitingJobs && s.activeJob
stats.nMssnOk++
pollState(idle)
d.cleanRoom('Room 5')
d.clearQueue()
check()
assert posts.size()==6
d.cleanRoom('Room 1')
check(active)
stats.nMssnF++
pollState(idle)
assert !s.activeJob && !s.waitingJobs && posts.size()==6
d.cleanRoom('Room 1')
d.handleJobCheck([hasError:{true}],requests.last()[2])
assert !s.checkToken && !s.waitingJobs && posts.size()==6
b.settings.busyMode='Replace'
d.cleanRoom('Room 1')
check(active)
assert posts.size()==7
d.handleJob([hasError:{true}],posts.last()[2])
assert !s.activeJob
println 'Queue checks passed'
b.settings.busyMode='Queue'
d.createFavorite('Two rooms','Room 3,Room 1')
d.assignFavoriteButton(4,'Two rooms')
before=requests.size()
d.push('19')
d.push('29')
d.push(19)
assert events.roomSelection=='Room 3, Room 1, Room 5'
assert events.selectionTile.contains("rr-5")
d.push(25)
d.push(25)
assert events.roomSelection=='Room 3, Room 5, Room 1'
d.push(14)
d.push(15)
assert requests.size()==before && posts.size()==7
d.push(19)
d.push(29)
d.push(15)
d.push(15)
assert events.roomSelection=='None' && requests.size()==before+1
check()
assert posts.size()==8 && posts.last()[1].body.regions*.region_id==['3','1','5']
d.push(29)
d.deleteRoom('Room 5')
assert events.roomSelection=='None'
d.deleteRoom('Room 3')
d.push(19)
assert events.roomSelection=='None'
println 'Room picker checks passed'
