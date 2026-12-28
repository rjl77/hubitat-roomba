/**
 *  Roomba (Rest980 Enhanced) — Hubitat Driver
 *  Version: 1.8.0 — Modified by rjl77 on 2026-12-27
 *  Autor: Ricardo Nogueira Garcia
 *  Repositório: https://github.com/rngarcia/hubitat
 *  Gostou? Buy me a beer: https://www.paypal.com/donate/?business=rngarcia%40gmail.com&currency_code=USD
 *
 *  Changelog:
 *  v1.8.0 (2026-12-27) - rjl77
 *    - Local mission history, outcome counters and last successful room jobs.
 *  v1.7.0 (2026-12-27) - rjl77
 *    - Ordered room picker with Favorite expansion and explicit submission.
 *  v1.6.0 (2026-12-27) - rjl77
 *    - Local JSON configuration backup, validation and restore via Hubitat File Manager.
 *  v1.5.0 (2026-12-27) - rjl77
 *    - Added completion-gated queue, busy mode and Clear Queue button.
 *  v1.4.0 (2026-12-27) - rjl77
 *    - Numbered dashboard buttons for local Favorites and robot controls.
 *  v1.3.0 (2026-12-27) - rjl77
 *    - Ordered room cleaning and reusable local Favorites via asynchronous JSON POST.
 *  v1.2.0 (2026-12-27) - rjl77
 *    - Added read-only Smart Map capture and persistent named room management.
 *    - Separate enhanced driver identity. Original controls and polling retained.
 *  v1.1.0 (2026-11-04) - RNG
 *    - Corrige o agendamento: intervalos de 60 s ou mais geravam uma expressao cron invalida (incremento > 59);
 *      agora usa minutos a partir de 60 s (padrao 60 s)
 *    - Consulta ao rest980 assincrona (asynchttpGet): nao prende mais o hub ate 10 s por chamada
 *    - Eventos so quando o valor muda (antes, switch e lastActivity eram isStateChange a cada consulta e o
 *      refresh enviava cerca de 13 eventos por chamada); lastActivity passa a marcar a ultima mudanca de status
 *    - Backoff depois de 3 falhas seguidas (ate 15 min) e aviso no log so na 1a falha e a cada 10
 *    - updated()/initialize() nao fazem mais a consulta de forma sincrona; debug desligado por padrao
 *  v1.0.1 (2026-10-21) - RNG
 *    - Publicado em rngarcia/hubitat: cabeçalho padronizado, namespace "rng" e importUrl
 *    - Autor ajustado (desenvolvido com assistência de IA); conceitos do driver Roomba de Aaron Ward
 *  (histórico anterior no bloco de comentário abaixo)
 */
/**
 * Standalone Roomba (Rest980) Driver for Hubitat
 * - Does NOT require the iRobot Scheduler app
 * - Polls Rest980 for state and controls the robot via local REST endpoints
 *
 * Based on PrayerfulDrop/Aaron Ward concepts but refactored to standalone driver.
 */

import groovy.json.JsonSlurper
import groovy.json.JsonOutput
import java.text.SimpleDateFormat

metadata {
    definition(name: "Roomba (Rest980 Enhanced)", namespace: "rjl77", author: "Ricardo Nogueira Garcia, rjl77",
        importUrl: "https://raw.githubusercontent.com/rjl77/hubitat-roomba/main/drivers/roomba-rest980/roomba-rest980.groovy"
    ) {
        capability "Battery"
        capability "Actuator"
        capability "Switch"
        capability "Refresh"
        capability "Initialize"
        capability "PushableButton"
        command "assignFavoriteButton", [[name: "Button (1-8)", type: "NUMBER"], [name: "Favorite name", type: "STRING"]]

        attribute "cleanStatus", "string"      // cleaning, docking, charging, idle, error, dead, stopped
        attribute "RoombaTile", "string"       // HTML tile string for dashboards
        attribute "lastActivity", "string"
        attribute "robotName", "string"
        attribute "robotSku", "string"
        attribute "robotSoftware", "string"
        attribute "missionMinutes", "number"   // mssnM
        attribute "binStatus", "string"        // good/full/missing/unknown
        attribute "tankStatus", "string"       // good/empty/missing/unknown
        attribute "notReadyCode", "string"     // error code if any
        attribute "rawPhase", "string"         // raw cleanMissionStatus.phase
        attribute "availableRooms", "string"
        attribute "mapStatus", "string"
        attribute "configurationStatus", "string"
        command "exportConfiguration"
        command "validateConfiguration", [[name: "Backup filename or JSON", type: "STRING"]]
        command "importConfiguration", [[name: "Replace configuration from filename or JSON", type: "STRING"]]
        attribute "availableFavorites", "string"
        attribute "lastJobResult", "string"
        attribute "queueStatus", "string"
        attribute "successfulMissions", "number"
        attribute "canceledMissions", "number"
        attribute "failedMissions", "number"
        attribute "lastMission", "string"
        attribute "lastMissionOutcome", "string"
        attribute "lastMissionMinutes", "number"
        attribute "lastSuccessfulJob", "string"
        attribute "lastCompletedAt", "string"
        attribute "roomLastCleaned", "string"
        command "listMissionHistory"
        command "lastCleaned", [[name: "Room name", type: "STRING"]]
        attribute "roomSelection", "string"
        attribute "selectionTile", "string"
        command "toggleRoom", [[name: "Room name", type: "STRING"]]
        command "addFavoriteToSelection", [[name: "Favorite name", type: "STRING"]]
        command "clearSelection"
        command "startSelection"
        attribute "currentJob", "string"
        attribute "nextJob", "string"
        attribute "jobsRemaining", "number"
        command "clearQueue"

        command "cleanRoom", [[name: "Room name", type: "STRING"]]
        command "cleanRooms", [[name: "Rooms in order (comma-separated)", type: "STRING"]]
        command "createFavorite", [[name: "Favorite name", type: "STRING"], [name: "Rooms in order (comma-separated)", type: "STRING"]]
        command "runFavorite", [[name: "Favorite name", type: "STRING"]]
        command "deleteFavorite", [[name: "Favorite name", type: "STRING"]]
        command "listFavorites"

        command "captureMap"
        command "showMap"
        command "captureRooms", [[name: "Room names in app order (comma-separated)", type: "STRING"]]
        command "addRoom", [[name: "Room name", type: "STRING"], [name: "Region ID", type: "STRING"]]
        command "deleteRoom", [[name: "Room name", type: "STRING"]]
        command "listRooms"

        command "start"
        command "stop"
        command "pause"
        command "resume"
        command "dock"
        command "setCarpetBoost", ["string"]     // auto/performance/eco
        command "setEdgeClean", ["string"]       // on/off
        command "setCleaningPasses", ["string"]  // auto/one/two
        command "setAlwaysFinish", ["string"]    // on/off
    }

    preferences {
        input "restIP", "text", title: "Rest980 Server IP", required: true
        input "restPort", "number", title: "Rest980 Server Port", required: true, defaultValue: 3000
        input "pollSeconds", "number", title: "Polling interval (seconds, 5 to 3600)", required: true, defaultValue: 60, range: "5..3600"
        input "logEnable", "bool", title: "Enable debug logging (turns off after 30 min)", required: true, defaultValue: false
        input "infoEnable", "bool", title: "Enable info logging", required: true, defaultValue: true
        input "busyMode", "enum", title: "When cleaning is in progress", options: ["Queue","Ignore","Replace"], defaultValue: "Queue"
    }
}

/* ----------------------------- Lifecycle ----------------------------- */

def installed() {
    if (infoEnable) log.info "${device.displayName} installed"
    initialize()
}

def updated() {
    if (infoEnable) log.info "${device.displayName} updated"
    unschedule()
    initialize()
    if (logEnable) runIn(1800, "logsOff") // 30 min
}

def initialize() {
    if (infoEnable) log.info "${device.displayName} initializing..."
    state.errorStartMs = state.errorStartMs ?: 0L
    state.batteryZeroStartMs = state.batteryZeroStartMs ?: 0L
    state.lastSeenMs = state.lastSeenMs ?: 0L
    state.lastStatus = state.lastStatus ?: "idle"
    state.failCount = 0
    state.pendingCapture = null
    clearSelection()
    if (state.activeJob || state.checkToken || state.waitingJobs) cancelJobs("Reinitialized. Queue cleared.")
    if (!device.currentValue("lastJobResult")) sendIfChanged("lastJobResult", "No job submitted")
    if (state.rooms == null) state.rooms = [:]
    publishHistory()
    if (state.favorites == null) state.favorites = [:]
    publishFavorites()
    publishRooms()
    publishMapStatus()

    // first refresh shortly after, outside of installed()/updated()
    runIn(2, "refresh")
    schedulePolling()
}

private void schedulePolling() {
    Integer s = Math.max(5, Math.min(3600, safeInt(pollSeconds, 60)))
    if (s < 60) {
        // Quartz: seconds field accepts increments up to 59
        schedule("0/${s} * * * * ?", "poll")
        if (infoEnable) log.info "${device.displayName} polling every ${s} s"
    } else {
        Integer m = Math.min(59, Math.max(1, Math.round(s / 60.0) as Integer))
        schedule("0 0/${m} * * * ?", "poll")
        if (infoEnable) log.info "${device.displayName} polling every ${m} min"
    }
}

def logsOff() {
    log.warn "Debug logging disabled"
    device.updateSetting("logEnable", [value: "false", type: "bool"])
}

/* ----------------------------- Commands ----------------------------- */

def on() { start() }
def off() { stop() }

def start()  { cancelJobs("Manual start"); action("/api/local/action/start", true) }
def stop()   { cancelJobs("Stop requested"); action("/api/local/action/stop", true) }
def pause()  { action("/api/local/action/pause",  true) }
def resume() { action("/api/local/action/resume", true) }
def dock()   { cancelJobs("Dock requested"); action("/api/local/action/dock", true) }

def setCarpetBoost(String mode) {
    if (!mode) return
    action("/api/local/config/carpetBoost/${mode}", false)
}
def setEdgeClean(String mode) {
    if (!mode) return
    action("/api/local/config/edgeClean/${mode}", false)
}
def setCleaningPasses(String mode) {
    if (!mode) return
    action("/api/local/config/cleaningPasses/${mode}", false)
}
def setAlwaysFinish(String mode) {
    if (!mode) return
    action("/api/local/config/alwaysFinish/${mode}", false)
}

// Scheduled entry point: applies backoff after repeated failures, then refreshes
def poll() {
    Integer fails = safeInt(state.failCount, 0)
    if (fails >= 3) {
        Long wait = Math.min(fails * 60000L, 900000L)
        if (now() - (state.lastTryMs ?: 0L) < wait) {
            if (logEnable) log.debug "Rest980 backoff (${fails} failures), skipping poll"
            return
        }
    }
    refresh()
}

def refresh() {
    if (!restIP || !restPort) {
        log.warn "Rest980 settings missing (restIP/restPort)"
        return
    }
    state.lastTryMs = now()
    try {
        asynchttpGet("handleState", [
            uri: "http://${restIP}:${restPort}",
            path: "/api/local/info/state",
            contentType: "application/json",
            timeout: 10
        ])
    } catch (e) {
        pollFailed("${e}")
    }
}

def handleState(resp, data) {
    if (resp.hasError() || resp.status != 200) {
        pollFailed(resp.hasError() ? resp.getErrorMessage() : "HTTP ${resp.status}")
        return
    }
    def json = null
    try {
        json = resp.json
    } catch (e) {
        try { json = new JsonSlurper().parseText(resp.data) } catch (e2) { json = null }
    }
    if (!(json instanceof Map)) {
        pollFailed("unexpected response")
        return
    }
    if (safeInt(state.failCount, 0) > 0 && infoEnable) log.info "${device.displayName}: Rest980 reachable again"
    state.failCount = 0
    state.lastSeenMs = now()
    processState(json)
    if (!device.currentValue("selectionTile")) publishSelection()
    observeHistory(json)
    trackJob(json)
    publishQueue()
}

private void pollFailed(String why) {
    Integer n = safeInt(state.failCount, 0) + 1
    state.failCount = n
    if (n >= 3 && (state.activeJob || state.checkToken)) cancelJobs("Lost contact. Queue cleared.")
    if (n == 1 || n % 10 == 0) log.warn "${device.displayName}: Rest980 poll failed (${why}), consecutive failures: ${n}"
}

private void processState(def data) {
    observeMaps(data.pmaps)
    // Basic identity
    safeSend("robotName", data?.name?.toString())
    safeSend("robotSku", data?.sku?.toString())
    safeSend("robotSoftware", data?.softwareVer?.toString())

    // Battery
    def bat = safeInt(data?.batPct, null)
    if (bat != null) sendIfChanged("battery", bat, "%")

    // Mission
    def mssnM = safeInt(data?.cleanMissionStatus?.mssnM, 0)
    sendIfChanged("missionMinutes", mssnM)

    // Bin/Tank
    updateBinTank(data)

    // State machine
    def phase = data?.cleanMissionStatus?.phase?.toString()
    safeSend("rawPhase", phase)

    def notReady = data?.cleanMissionStatus?.notReady?.toString()
    safeSend("notReadyCode", notReady ?: "")

    def status = computeStatus(phase, notReady, bat, mssnM)
    boolean statusChanged = device.currentValue("cleanStatus")?.toString() != status
    safeSend("cleanStatus", status)

    // Switch state
    sendIfChanged("switch", status == "cleaning" ? "on" : "off")

    // Last activity: time of the last status change
    if (statusChanged) sendEvent(name: "lastActivity", value: fmtNow())

    // Tile
    roombaTile(status, bat ?: 0, mssnM)

    state.lastStatus = status
}

/* -------------------------- Local configuration backup -------------------------- */

private void configurationResult(String message, boolean failed = false) {
    if (failed) log.warn message
    else if (infoEnable) log.info message
    sendIfChanged("configurationStatus", message)
}

// Schema 1 contains only the four registries. Check every nested field before
// serialization as well as on import so added state fields cannot leak into files.
private boolean exactFields(def item, List fields) {
    return item instanceof Map && item.size() == fields.size() && fields.every { item.containsKey(it) }
}

private boolean backupName(def value) {
    return value instanceof String && value == value.trim() && validRoomName(value) &&
        !value.contains("<") && !value.contains(">")
}

private String configurationProblem(def config) {
    if (!exactFields(config, ["schemaVersion","smartMap","rooms","favorites","favoriteButtons"]) ||
        config.schemaVersion != 1) return "Expected a Roomba schema 1 backup."
    def smart = config.smartMap
    if (!exactFields(smart, ["pmapId","userPmapvId"]) || !validId(smart.pmapId) ||
        !validId(smart.userPmapvId)) return "Missing or invalid Smart Map."
    if (!(config.rooms instanceof Map) || !(config.favorites instanceof Map) ||
        !(config.favoriteButtons instanceof Map)) return "Invalid configuration registries."

    Set ids = [] as Set
    for (def key in config.rooms.keySet()) {
        def room = config.rooms[key]
        if (!exactFields(room, ["name","regionId","type","pmapId"]) ||
            !backupName(room.name) || key != room.name.toLowerCase() || room.pmapId != smart.pmapId ||
            room.type != "rid" || !(room.regionId instanceof String) ||
            !(room.regionId ==~ /[0-9]+/) || !ids.add(room.regionId)) return "Invalid or duplicate room mapping."
    }
    for (def key in config.favorites.keySet()) {
        def favorite = config.favorites[key]
        if (!exactFields(favorite, ["name","labels","mission"]) || !backupName(favorite.name) ||
            key != favorite.name.toLowerCase()) return "Invalid Favorite name or fields."
        def mission = favorite.mission
        if (!exactFields(mission, ["ordered","pmap_id","user_pmapv_id","regions"]) ||
            mission.ordered != 1 || mission.pmap_id != smart.pmapId || !validId(mission.user_pmapv_id) ||
            !(mission.regions instanceof List) || !mission.regions ||
            !(favorite.labels instanceof List) || favorite.labels.size() != mission.regions.size() ||
            !favorite.labels.every { backupName(it) } ||
            favorite.labels.collect { it.toLowerCase() }.toSet().size() != favorite.labels.size())
            return "Invalid Favorite mission or room list."
        // A snapshot may outlive a deleted or renamed room. Preserve its own IDs.
        Set regions = [] as Set
        for (def region in mission.regions) {
            if (!exactFields(region, ["type","region_id"]) || region.type != "rid" ||
                !(region.region_id instanceof String) || !(region.region_id ==~ /[0-9]+/) ||
                !regions.add(region.region_id)) return "Invalid or duplicate Favorite region."
        }
    }
    for (def slot in config.favoriteButtons.keySet()) {
        def key = config.favoriteButtons[slot]
        if (!(slot ==~ /[1-8]/) || !(key instanceof String) || !config.favorites.containsKey(key))
            return "Invalid button number or unknown Favorite."
    }
    return null
}

def exportConfiguration() {
    Map config = [schemaVersion:1, smartMap:state.smartMap, rooms:state.rooms,
        favorites:state.favorites, favoriteButtons:state.favoriteButtons ?: [:]]
    String problem = configurationProblem(config)
    if (problem) {
        configurationResult("Export failed. ${problem}", true)
        return
    }
    String filename = "roomba-${device.id}-${now()}.json"
    try {
        byte[] bytes = JsonOutput.toJson(config).getBytes("UTF-8")
        uploadHubFile(filename, bytes)
    } catch (ignored) {
        configurationResult("Export failed. Check Hubitat File Manager.", true)
        return
    }
    configurationResult("Exported ${filename}")
}

def validateConfiguration(String source) { readConfiguration(source, false) }
def importConfiguration(String source) { readConfiguration(source, true) }

private void readConfiguration(String source, boolean apply) {
    String raw = source?.trim()
    if (!raw || (!raw.startsWith("{") && !(raw ==~ /roomba-[0-9]+-[0-9]+\.json/))) {
        configurationResult("Enter a generated backup filename or JSON object.", true)
        return
    }
    def config
    try {
        if (!raw.startsWith("{")) raw = new String(downloadHubFile(raw), "UTF-8").trim()
        if (!raw.endsWith("}")) {
            configurationResult("Incomplete backup JSON.", true)
            return
        }
        config = parseJson(raw)
        String problem = configurationProblem(config)
        if (problem) {
            configurationResult(problem, true)
            return
        }
    } catch (ignored) {
        configurationResult("Cannot read backup. Check the filename or JSON.", true)
        return
    }
    if ((state.smartMap && state.smartMap.pmapId != config.smartMap.pmapId) ||
        (state.reportedMaps && !state.reportedMaps.containsKey(config.smartMap.pmapId))) {
        configurationResult("Backup map differs from this device. Check showMap.", true)
        return
    }
    String summary = "${config.rooms.size()} rooms, ${config.favorites.size()} Favorites, ${config.favoriteButtons.size()} buttons"
    if (!apply) {
        String warning = state.smartMap && state.smartMap.userPmapvId != config.smartMap.userPmapvId ?
            " Mission version will change." : ""
        configurationResult("Valid: ${summary}. Import replaces the configuration.${warning}")
        return
    }
    if (state.activeJob || state.waitingJobs || state.checkToken || state.pendingJobUntil || state.pendingCapture) {
        configurationResult("Restore blocked during a job, queued request or capture.", true)
        return
    }
    state.smartMap = config.smartMap
    state.rooms = config.rooms
    state.favorites = config.favorites
    state.favoriteButtons = config.favoriteButtons
    publishRooms()
    publishFavorites()
    publishMapStatus()
    configurationResult("Restored ${summary}. Verify dashboard button labels.")
}

/* ------------------------- Single-map room registry ------------------------- */

private boolean validId(def value) {
    return value instanceof String && value ==~ /[A-Za-z0-9_-]+/
}

private boolean validRoomName(String value) {
    return value && !(value =~ /[,\p{Cntrl}]/)
}

private void publishRooms() {
    clearSelection()
    def names = (state.rooms ?: [:]).values().collect { it.name }.sort()
    sendIfChanged("availableRooms", names.join(", "))
}

private void publishMapStatus() {
    def id = state.smartMap?.pmapId
    def status = !id ? "unconfigured" :
        (state.reportedMaps && !state.reportedMaps.containsKey(id) ? "reviewRequired" : "configured")
    sendIfChanged("mapStatus", status)
}

// pmaps reports revisions that can differ from the working user_pmapv_id.
private void observeMaps(def entries) {
    if (!(entries instanceof List) || !entries) return
    Map maps = [:]
    for (def entry in entries) {
        if (!(entry instanceof Map) || entry.size() != 1) return
        entry.each { id, version ->
            if (validId(id) && validId(version)) maps[id] = version
        }
    }
    if (maps.size() != entries.size() || maps == state.reportedMaps) return
    state.reportedMaps = maps
    publishMapStatus()
}

def showMap() {
    log.info "Configured map: ${state.smartMap?.pmapId ?: 'none'}, mission version: ${state.smartMap?.userPmapvId ?: 'none'}, last reported maps: ${state.reportedMaps ?: 'none'}"
}

def listRooms() {
    def rows = (state.rooms ?: [:]).values().collect { "${it.name} (${it.regionId})".toString() }.sort()
    log.info "Registered rooms: ${rows.join(', ') ?: 'none'}"
}

def addRoom(String name, String regionId) {
    if (!state.smartMap?.pmapId) {
        log.warn "Capture a map before adding rooms."
        return
    }
    name = name?.trim()
    regionId = regionId?.trim()
    if (!validRoomName(name) || !(regionId ==~ /[0-9]+/)) {
        log.warn "Enter one room name and a numeric region ID."
        return
    }
    saveRooms(state.smartMap, [name], [regionId])
}

def deleteRoom(String name) {
    Map rooms = (state.rooms ?: [:]) + [:]
    if (!rooms.remove(name?.trim()?.toLowerCase())) {
        log.warn "Unknown room. Use listRooms to check registered names."
        return
    }
    state.pendingCapture = null
    state.rooms = rooms
    publishRooms()
}

def captureMap() { requestCapture([]) }

def captureRooms(String names) {
    def labels = (names ?: "").split(",", -1).collect { it.trim() }
    if (!labels.every { validRoomName(it) } || labels.collect { it.toLowerCase() }.toSet().size() != labels.size()) {
        log.warn "Provide unique, nonempty room names in app order."
        return
    }
    requestCapture(labels)
}

private void requestCapture(List labels) {
    if (!restIP || !restPort) {
        log.warn "Set the Rest980 server and port before capture."
        return
    }
    Long token = (state.captureSequence ?: 0L) + 1L
    state.captureSequence = token
    state.pendingCapture = token
    try {
        asynchttpGet("handleCapture", [
            uri: "http://${restIP}:${restPort}", path: "/api/local/info/state",
            contentType: "application/json", timeout: 10
        ], [token: token, labels: labels])
    } catch (ignored) {
        state.pendingCapture = null
        log.warn "Could not request capture. Check Rest980 connectivity."
    }
}

def handleCapture(resp, data) {
    if (!state.pendingCapture || state.pendingCapture != data?.token) return
    state.pendingCapture = null
    def snapshot
    try {
        if (resp.hasError() || resp.status != 200) {
            log.warn "Rest980 capture failed. Check the server and retry."
            return
        }
        try { snapshot = resp.json } catch (ignored) { snapshot = new JsonSlurper().parseText(resp.data) }
    } catch (ignored) {
        log.warn "Cannot read Rest980 capture response."
        return
    }
    if (!(snapshot instanceof Map) || !activeAppMission(snapshot.cleanMissionStatus, snapshot.lastCommand)) {
        log.warn "Capture requires an active room cleaning started in the iRobot app. Retry during cleaning."
        return
    }
    def cmd = snapshot.lastCommand
    if (!validId(cmd.pmap_id) || !validId(cmd.user_pmapv_id) ||
        !(cmd.regions instanceof List) || !cmd.regions ||
        !cmd.regions.every { it instanceof Map && it.type == "rid" && it.region_id instanceof String && it.region_id ==~ /[0-9]+/ }) {
        log.warn "Missing map identifiers or unsupported regions. Only numbered rid rooms are supported."
        return
    }
    List ids = cmd.regions.collect { it.region_id }
    List labels = data.labels
    if (ids.toSet().size() != ids.size() || (labels && (cmd.ordered != 1 || labels.size() != ids.size()))) {
        log.warn "Use unique regions and ordered cleaning with one name per room. Received ${ids.size()} regions."
        return
    }
    Map config = [pmapId: cmd.pmap_id, userPmapvId: cmd.user_pmapv_id]
    if (state.smartMap && state.smartMap != config) {
        if (labels || state.rooms && state.smartMap.pmapId != config.pmapId) {
            log.warn "Map changed. Check showMap and use captureMap explicitly. Remove old rooms before changing map IDs."
            return
        }
        log.warn "Updating captured map configuration. Verify room assignments."
    }
    saveRooms(config, labels, ids)
    observeMaps(snapshot.pmaps)
}

private boolean activeAppMission(def mission, def cmd) {
    if (!(mission instanceof Map) || mission.phase != "run" || mission.cycle != "clean" ||
        !(cmd instanceof Map) || cmd.command != "start" || cmd.initiator != "rmtApp") return false
    // Compare robot timestamps in seconds. Mission start can lag the app command.
    if (!(mission.mssnStrtTm instanceof Number) || !(cmd.time instanceof Number)) return false
    return cmd.time > 0 && Math.abs(mission.mssnStrtTm.longValue() - cmd.time.longValue()) <= 120L
}

private void saveRooms(Map config, List labels, List ids) {
    Map rooms = (state.rooms ?: [:]) + [:]
    boolean replaced = false
    labels.eachWithIndex { name, index ->
        String key = name.toLowerCase()
        if (rooms.containsKey(key)) replaced = true
        rooms[key] = [name: name, regionId: ids[index], type: "rid", pmapId: config.pmapId]
    }
    if (rooms.values().collect { it.regionId }.toSet().size() != rooms.size()) {
        log.warn "Region already assigned to another name. Check listRooms before retrying."
        return
    }
    if (replaced) log.warn "Replacing existing room mappings by name."
    state.pendingCapture = null
    state.smartMap = config
    state.rooms = rooms
    publishRooms()
    publishMapStatus()
    if (infoEnable) log.info "Map configured. Saved ${labels.size()} room mappings."
}

/* ---------------------- Ordered rooms and local Favorites ---------------------- */

private void jobError(String message) {
    log.warn message
    sendIfChanged("lastJobResult", message)
    publishQueue()
}

private Map resolveRooms(String names) {
    List labels = []
    List regions = []
    for (String entry in (names ?: "").split(",", -1)) {
        String label = entry.trim()
        def room = state.rooms?.get(label.toLowerCase())
        if (!validRoomName(label) || !(room instanceof Map)) {
            jobError("Empty or unknown room. Check availableRooms.")
            return null
        }
        if (room.pmapId != state.smartMap?.pmapId) {
            jobError("Room belongs to another map. Verify room assignments.")
            return null
        }
        labels << room.name
        regions << [region_id: room.regionId, type: room.type]
    }
    return [labels: labels, mission: [ordered: 1, pmap_id: state.smartMap?.pmapId,
        user_pmapv_id: state.smartMap?.userPmapvId, regions: regions]]
}

// Revalidate saved snapshots at submission and construct only supported fields.
private Map checkedMission(def mission) {
    if (!(mission instanceof Map) || mission.ordered != 1 ||
        !validId(mission.pmap_id) || !validId(mission.user_pmapv_id) ||
        !(mission.regions instanceof List) || !mission.regions) {
        jobError("Incomplete mission. Check showMap and the requested rooms.")
        return null
    }
    if (mission.pmap_id != state.smartMap?.pmapId ||
        mission.user_pmapv_id != state.smartMap?.userPmapvId ||
        (state.reportedMaps && !state.reportedMaps.containsKey(mission.pmap_id))) {
        jobError("Map configuration changed. Verify showMap and recreate affected Favorites.")
        return null
    }
    List regions = []
    for (def region in mission.regions) {
        if (!(region instanceof Map) || region.type != "rid" ||
            !(region.region_id instanceof String) || !(region.region_id ==~ /[0-9]+/)) {
            jobError("Invalid room region. Check listRooms.")
            return null
        }
        regions << [region_id: region.region_id, type: "rid"]
    }
    if (regions.collect { it.region_id }.toSet().size() != regions.size()) {
        jobError("Specify each room only once.")
        return null
    }
    return [ordered: 1, pmap_id: mission.pmap_id, user_pmapv_id: mission.user_pmapv_id, regions: regions]
}

def cleanRoom(String name) {
    if (!validRoomName(name?.trim())) {
        jobError("Enter one room name. Use cleanRooms for multiple rooms.")
        return
    }
    cleanRooms(name)
}

def cleanRooms(String names) {
    Map job = resolveRooms(names)
    if (job) submitMission(job.mission, job.labels.join(", "))
}

private void publishFavorites() {
    def names = (state.favorites ?: [:]).values().collect { it.name }.sort()
    sendIfChanged("availableFavorites", names.join(", "))
}

def createFavorite(String name, String names) {
    name = name?.trim()
    if (!validRoomName(name)) {
        jobError("Enter a Favorite name without commas.")
        return
    }
    Map job = resolveRooms(names)
    if (!job) return
    Map mission = checkedMission(job.mission)
    if (!mission) return
    String key = name.toLowerCase()
    Map favorites = (state.favorites ?: [:]) + [:]
    if (favorites.containsKey(key)) log.warn "Replacing Favorite: ${name}"
    favorites[key] = [name: name, labels: job.labels, mission: mission]
    state.favorites = favorites
    publishFavorites()
    if (infoEnable) log.info "Saved Favorite ${name}: ${job.labels.join(', ')}"
}

def listFavorites() {
    def rows = (state.favorites ?: [:]).values().collect {
        "${it.name}: ${it.labels.join(' -> ')}".toString()
    }.sort()
    log.info "Local Favorites: ${rows.join(' | ') ?: 'none'}"
}

def deleteFavorite(String name) {
    Map favorites = (state.favorites ?: [:]) + [:]
    if (!favorites.remove(name?.trim()?.toLowerCase())) {
        jobError("Unknown Favorite. Check availableFavorites.")
        return
    }
    state.favorites = favorites
    state.favoriteButtons = (state.favoriteButtons ?: [:]).findAll { k, v -> favorites.containsKey(v) }
    publishFavorites()
}

// Keep dashboard assignments stable when Favorites are added, sorted or removed.
def assignFavoriteButton(buttonNumber, String name) {
    Integer slot = safeInt(buttonNumber, 0)
    String key = name?.trim()?.toLowerCase()
    if (slot < 1 || slot > 8 || !key || !state.favorites?.containsKey(key)) {
        log.warn "Choose button 1 through 8 and an existing Favorite."
        return
    }
    Map bindings = (state.favoriteButtons ?: [:]) + [:]
    bindings[slot.toString()] = key
    state.favoriteButtons = bindings
    if (!device.currentValue("lastJobResult")) sendIfChanged("lastJobResult", "No job submitted")
    if (infoEnable) log.info "Assigned button ${slot} to ${state.favorites[key].name}"
}

// Room buttons are keyed to numeric region IDs, independent of alphabetical order.
private Map selectableRooms() {
    Map slots = [:]
    (state.rooms ?: [:]).each { key, room ->
        Integer id = safeInt(room.regionId, -1)
        if (id >= 0 && id <= 999 && id.toString() == room.regionId) slots[id + 24] = room
    }
    return slots
}

private void publishSelection() {
    Map slots = selectableRooms()
    sendIfChanged("numberOfButtons", slots ? slots.keySet().max() : 23)
    List names = []
    List html = []
    for (def id in (state.selectedRegions ?: [])) {
        def room = state.rooms.values().find { it.regionId == id }
        if (!room) continue
        names << room.name
        String escaped = room.name.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
        html << "<span class='rr-${id}'>${names.size()}. ${escaped}</span>".toString()
    }
    sendIfChanged("roomSelection", names ? names.join(", ") : "None")
    sendIfChanged("selectionTile", html ? html.join(" &nbsp; ") : "Tap rooms or add a Favorite")
}

def clearSelection() {
    state.selectedRegions = []
    publishSelection()
}

def toggleRoom(String name) {
    def room = state.rooms?.get(name?.trim()?.toLowerCase())
    if (!room) {
        jobError("Unknown room. Check availableRooms.")
        return
    }
    List ids = (state.selectedRegions ?: []) + []
    if (ids.contains(room.regionId)) ids = ids - [room.regionId]
    else ids << room.regionId
    state.selectedRegions = ids
    publishSelection()
}

def addFavoriteToSelection(String name) {
    def favorite = state.favorites?.get(name?.trim()?.toLowerCase())
    if (!favorite) {
        jobError("Unknown Favorite. Check availableFavorites.")
        return
    }
    Map body = checkedMission(favorite.mission)
    if (!body) return
    List ids = (state.selectedRegions ?: []) + []
    for (def region in body.regions) {
        if (!state.rooms.values().any { it.regionId == region.region_id }) {
            jobError("Favorite contains an unregistered room. Selection unchanged.")
            return
        }
        if (!ids.contains(region.region_id)) ids << region.region_id
    }
    state.selectedRegions = ids
    publishSelection()
}

def startSelection() {
    List ids = state.selectedRegions ?: []
    if (!ids) {
        jobError("Select rooms first.")
        return
    }
    List names = []
    for (def id in ids) {
        def room = state.rooms.values().find { it.regionId == id }
        if (!room) {
            jobError("Room mappings changed. Review the selection.")
            return
        }
        names << room.name
    }
    Map job = resolveRooms(names.join(","))
    if (job && job.mission.regions.collect { it.region_id } == ids &&
        submitMission(job.mission, names.join(", "))) clearSelection()
}

def push(buttonNumber) {
    Integer slot = safeInt(buttonNumber, 0)
    if (slot == 14) { clearSelection(); return }
    if (slot == 15) { startSelection(); return }
    if (slot >= 16 && slot <= 23) {
        addFavoriteToSelection(state.favoriteButtons?.get((slot - 15).toString()))
        return
    }
    if (slot >= 24) {
        toggleRoom(selectableRooms()[slot]?.name)
        return
    }
    String key = state.favoriteButtons?.get(slot.toString())
    if (slot < 1 || slot > 13 || (slot <= 8 && !key)) {
        jobError("Unassigned dashboard button.")
        return
    }
    sendEvent(name: "pushed", value: slot, isStateChange: true)
    switch (slot) {
        case 9: pause(); break
        case 10: resume(); break
        case 11: stop(); break
        case 12: dock(); break
        case 13: clearQueue(); break
        default: runFavorite(key)
    }
}

def runFavorite(String name) {
    def favorite = state.favorites?.get(name?.trim()?.toLowerCase())
    if (!(favorite instanceof Map)) {
        jobError("Unknown Favorite. Check availableFavorites.")
        return
    }
    submitMission(favorite.mission, favorite.name)
}

private void publishQueue() {
    List waiting = state.waitingJobs ?: []
    String current = state.activeJob?.label ?: "None"
    String next = waiting ? waiting[0].label : "None"
    sendIfChanged("currentJob", current)
    sendIfChanged("nextJob", next)
    sendIfChanged("jobsRemaining", waiting.size())
    String summary = waiting ? "${current} / Next: ${next} (${waiting.size()})" :
        (state.activeJob ? current : (device.currentValue("lastJobResult") ?: "Queue empty"))
    // Dashboard attribute tiles render HTML.
    sendIfChanged("queueStatus", summary.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
}

def clearQueue() {
    state.waitingJobs = []
    state.checkToken = null
    sendIfChanged("lastJobResult", "Queue cleared")
    publishQueue()
}

private void cancelJobs(String reason) {
    state.activeJob = null
    state.waitingJobs = []
    state.checkToken = null
    state.pendingJobUntil = null
    sendIfChanged("lastJobResult", reason)
    publishQueue()
}

private boolean submitMission(def mission, String label) {
    Map body = checkedMission(mission)
    if (!body) return false
    if (!restIP || !restPort) {
        jobError("Set the Rest980 server and port before cleaning.")
        return false
    }
    String mode = settings?.busyMode ?: "Queue"
    Map job = [body: body, label: label, mode: mode]
    if (state.activeJob || state.checkToken) {
        if (mode == "Replace" && !state.pendingJobUntil && !state.checkToken) {
            cancelJobs("Replacing job")
        } else if (mode != "Queue") {
            jobError("Robot busy or request pending.")
            return false
        }
    }
    List waiting = state.waitingJobs ?: []
    if (waiting.size() >= 8) {
        jobError("Queue full (8 waiting jobs).")
        return false
    }
    state.waitingJobs = waiting + [job]
    publishQueue()
    if (!state.activeJob && !state.checkToken) checkNextJob()
    return state.activeJob || state.checkToken != null
}

// A fresh read also detects jobs started outside Hubitat between scheduled polls.
private void checkNextJob() {
    Long token = (state.checkSequence ?: 0L) + 1L
    state.checkSequence = token
    state.checkToken = token
    state.checkStarted = now()
    try {
        asynchttpGet("handleJobCheck", [uri: "http://${restIP}:${restPort}",
            path: "/api/local/info/state", contentType: "application/json", timeout: 10], [token:token])
    } catch (ignored) {
        cancelJobs("State check failed. Queue cleared.")
    }
}

private Map missionCounts(def stats) {
    if (!(stats instanceof Map)) return null
    def values = [ok: stats.nMssnOk, cancelled: stats.nMssnC, failed: stats.nMssnF]
    return values.values().every { it instanceof Number && it >= 0 } ? values : null
}

private boolean readyForJob(Map m) {
    return m.cycle == "none" && m.phase in ["charge", "stop"] && m.error == 0 && m.notReady == 0
}

def handleJobCheck(resp, data) {
    if (!state.checkToken || data?.token != state.checkToken) return
    state.checkToken = null
    def snapshot
    try {
        if (!resp.hasError() && resp.status == 200) snapshot = resp.json
    } catch (ignored) { }
    def m = snapshot instanceof Map ? snapshot.cleanMissionStatus : null
    Map counts = missionCounts(snapshot instanceof Map ? snapshot.bbmssn : null)
    if (!(m instanceof Map) || !counts || m.error != 0) {
        cancelJobs("Cannot confirm mission state. Queue cleared.")
        return
    }
    observeMaps(snapshot.pmaps)
    List waiting = state.waitingJobs ?: []
    if (!waiting) return
    Map job = waiting[0]
    if (!readyForJob(m)) {
        if (m.cycle != "clean" || !m.missionId || !(m.phase in ["run","hmMidMsn","charge","stop","hmPostMsn","evac"])) {
            cancelJobs("Robot unavailable. Queue cleared.")
            return
        }
        if (job.mode == "Queue") {
            state.activeJob = [label:"Existing mission", counts:counts, id:m.missionId, since:now()]
            publishQueue()
            return
        }
        if (job.mode != "Replace") {
            cancelJobs("Ignored while busy")
            return
        }
    }
    Map body = checkedMission(job.body)
    if (!body) {
        cancelJobs("Invalid job or changed map. Queue cleared.")
        return
    }
    state.waitingJobs = waiting.drop(1)
    state.activeJob = [label:job.label, counts:counts, since:now(),
        mapId:body.pmap_id, regions:body.regions.collect { it.region_id }]
    publishQueue()
    postMission(body, job.label)
}

/* ------------------------- Observed mission history ------------------------- */

// Use the robot's mission ID across pauses, recharges and driver initialization.
// Only count an outcome observed for the same mission. The queue has its own
// readiness checks and never starts work from this history.
private void observeHistory(Map snapshot) {
    Map counts = missionCounts(snapshot.bbmssn)
    if (!counts) return
    sendIfChanged("successfulMissions", counts.ok)
    sendIfChanged("canceledMissions", counts.cancelled)
    sendIfChanged("failedMissions", counts.failed)

    def m = snapshot.cleanMissionStatus
    if (!(m instanceof Map) || !validId(m.missionId)) return
    Map pending = state.observedMission
    if (pending && pending.id != m.missionId) {
        state.observedMission = null
        pending = null
    }
    if (m.cycle == "clean") {
        if (!pending && state.lastRecordedMission != m.missionId &&
            m.phase in ["run", "stop", "charge", "hmMidMsn", "hmPostMsn", "evac"]) {
            Long started = m.mssnStrtTm instanceof Number ? m.mssnStrtTm.longValue() * 1000L : 0L
            Long seen = now()
            if (started <= 0 || started > seen || seen - started > 86400000L) started = seen
            pending = [id:m.missionId, started:started, counts:counts, label:"Cleaning", rooms:[]]
        }
        if (pending && !pending.rooms) {
            Map details = observedRooms(snapshot, m)
            if (details) pending = pending + details
        }
        if (pending && state.observedMission != pending) state.observedMission = pending
        return
    }
    if (!pending || m.cycle != "none") return
    Map delta = counts.collectEntries { key, value -> [(key): value - pending.counts[key]] }
    if (delta.values().every { it == 0 }) return
    state.observedMission = null
    state.lastRecordedMission = pending.id
    if (delta.values().any { it < 0 } || delta.values().sum() != 1) return

    Long ended = now()
    String outcome = delta.ok ? "Completed" : (delta.cancelled ? "Canceled" : "Failed")
    Map entry = [label:pending.label, outcome:outcome, ended:ended, started:pending.started,
        minutes:Math.max(0L, ended - pending.started).intdiv(60000L), rooms:pending.rooms,
        mapId:pending.mapId]
    state.missionHistory = ([entry] + (state.missionHistory ?: [])).take(20)
    if (delta.ok) {
        state.lastSuccessfulMission = entry
        Map cleaned = (state.roomCompletions ?: [:]) + [:]
        entry.rooms.each { room -> cleaned[room.id] = [mapId:entry.mapId, ended:ended] }
        if (entry.rooms) state.roomCompletions = cleaned
    }
    publishHistory()
}

private Map observedRooms(Map snapshot, Map m) {
    def cmd = snapshot.lastCommand
    if (!(cmd instanceof Map) || cmd.command != "start" || !validId(cmd.pmap_id) ||
        !(cmd.time instanceof Number) || !(m.mssnStrtTm instanceof Number) ||
        Math.abs(m.mssnStrtTm.longValue() - cmd.time.longValue()) > 120L ||
        !(cmd.regions instanceof List) || !cmd.regions) return null
    List rooms = []
    for (def region in cmd.regions) {
        if (!(region instanceof Map) || region.type != "rid" || !(region.region_id instanceof String) ||
            !(region.region_id ==~ /[0-9]+/)) return null
        def room = (state.rooms ?: [:]).values().find {
            it.pmapId == cmd.pmap_id && it.regionId == region.region_id
        }
        rooms << [id:region.region_id, name:room?.name ?: "Room ${region.region_id}".toString()]
    }
    Map job = state.activeJob
    boolean matches = job && cmd.initiator == "localApp" && job.mapId == cmd.pmap_id &&
        job.regions == rooms.collect { it.id } && (!job.id || job.id == m.missionId)
    return [label:matches ? job.label : rooms.collect { it.name }.join(", "), rooms:rooms, mapId:cmd.pmap_id]
}

private String historyTime(Long ms) {
    def fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm")
    if (location?.timeZone) fmt.setTimeZone(location.timeZone)
    return fmt.format(new Date(ms))
}

private String historyLine(Map entry) {
    return "${historyTime(entry.ended)} | ${entry.outcome} | ${entry.label} | ${entry.minutes} min"
}

private void publishHistory() {
    List history = state.missionHistory ?: []
    if (history) {
        Map latest = history[0]
        sendIfChanged("lastMission", historyLine(latest))
        sendIfChanged("lastMissionOutcome", latest.outcome)
        sendIfChanged("lastMissionMinutes", latest.minutes, "min")
    }
    Map success = state.lastSuccessfulMission
    if (success) {
        sendIfChanged("lastSuccessfulJob", success.label)
        sendIfChanged("lastCompletedAt", historyTime(success.ended))
    }
}

def listMissionHistory() {
    List history = state.missionHistory ?: []
    if (!history) log.info "No confirmed missions recorded yet."
    history.each { entry ->
        String names = entry.rooms.collect { it.name }.join(", ")
        log.info historyLine(entry) + (names && names != entry.label ? " | ${names}" : "")
    }
}

def lastCleaned(String name) {
    def room = state.rooms?.get(name?.trim()?.toLowerCase())
    if (!room) {
        log.warn "Unknown room. Check availableRooms."
        return
    }
    def record = state.roomCompletions?.get(room.regionId)
    String stamp = record?.mapId == room.pmapId ? historyTime(record.ended) : "No recorded success"
    String result = "${room.name}: ${stamp}"
    sendIfChanged("roomLastCleaned", result)
    log.info result
}

// Require exactly one success since dispatch. Docking, pausing and idle alone
// cannot release a queued job. Unexpected results discard pending starts.
private void trackJob(def snapshot) {
    if (state.checkToken && now() - state.checkStarted > 15000L) {
        cancelJobs("State check expired. Queue cleared.")
        return
    }
    Map current = state.activeJob
    if (!current) return
    if (now() - current.since > 43200000L || (state.pendingJobUntil && now() > state.pendingJobUntil)) {
        cancelJobs("Job confirmation expired. Queue cleared.")
        return
    }
    if (state.pendingJobUntil) return
    def m = snapshot.cleanMissionStatus
    Map counts = missionCounts(snapshot.bbmssn)
    if (!(m instanceof Map) || !counts) return
    Map baseline = current.counts
    if (m.error != 0 || counts.cancelled != baseline.cancelled || counts.failed != baseline.failed ||
        counts.ok < baseline.ok || counts.ok > baseline.ok + 1 ||
        (m.cycle == "clean" && current.id && m.missionId && current.id != m.missionId)) {
        cancelJobs("Mission interrupted. Queue cleared.")
        return
    }
    if (m.cycle == "clean" && m.missionId && !current.id) {
        state.activeJob = current + [id:m.missionId]
    }
    if (readyForJob(m) && counts.ok == baseline.ok + 1) {
        state.activeJob = null
        sendIfChanged("lastJobResult", "Completed: ${current.label}")
        publishQueue()
        if (state.waitingJobs) checkNextJob()
    } else if (readyForJob(m) && now() - current.since > 120000L) {
        cancelJobs("Completion unconfirmed. Queue cleared.")
    }
}

private void postMission(Map body, String label) {
    Long token = (state.jobSequence ?: 0L) + 1L
    state.jobSequence = token
    state.pendingJobUntil = now() + 15000L
    try {
        asynchttpPost("handleJob", [
            uri: "http://${restIP}:${restPort}", path: "/api/local/action/cleanRoom",
            requestContentType: "application/json", contentType: "application/json",
            body: body, timeout: 10
        ], [token: token, label: label])
        sendIfChanged("lastJobResult", "Submitting: ${label}")
    } catch (ignored) {
        state.pendingJobUntil = null
        cancelJobs("Submission failed. Queue cleared. Check robot status.")
    }
}

def handleJob(resp, data) {
    if (!state.pendingJobUntil || data?.token != state.jobSequence) return
    state.pendingJobUntil = null
    if (!resp || resp.hasError() || resp.status != 200) {
        cancelJobs("Submission unconfirmed: ${data.label}. Queue cleared.")
        return
    }
    sendIfChanged("lastJobResult", "Submitted: ${data.label}")
    if (infoEnable) log.info "Submitted cleaning job: ${data.label}"
    runIn(2, "refresh")
}

/* ----------------------------- Internals ----------------------------- */

private void action(String path, boolean refreshAfter) {
    def resp = executeAction(path)
    if (resp == null && infoEnable) log.warn "Action failed: ${path}"
    if (refreshAfter) runIn(2, "refresh")
}

private Map executeAction(String path) {
    if (!restIP || !restPort) {
        log.warn "Rest980 settings missing (restIP/restPort)"
        return null
    }

    def params = [
        uri: "http://${restIP}:${restPort}",
        path: path,
        contentType: "application/json",
        timeout: 10
    ]

    try {
        Map result = null
        httpGet(params) { r ->
            // Hubitat gives r.data as parsed object if JSON
            result = [status: r.status, data: r.data, headers: r.headers]
        }
        return result
    } catch (e) {
        if (logEnable) log.error "Rest980 error calling ${path}: ${e}"
        return null
    }
}

private void updateBinTank(def data) {
    // Roomba
    if (data?.bin != null) {
        def bin = "unknown"
        if (data.bin.present == false) bin = "missing"
        else if (data.bin.full == true) bin = "full"
        else bin = "good"
        safeSend("binStatus", bin)
        safeSend("tankStatus", "unknown")
        return
    }

    // Braava-ish
    if (data?.tankLvl != null) {
        def tank = "unknown"
        try {
            if (data?.detectedPad?.toString()?.contains("Wet")) {
                if (data?.mopReady?.tankPresent == false) tank = "missing"
                else if (safeInt(data.tankLvl, 0) == 0) tank = "empty"
                else tank = "good"
            }
        } catch (ignored) { }
        safeSend("tankStatus", tank)
        safeSend("binStatus", "unknown")
        return
    }

    safeSend("binStatus", "unknown")
    safeSend("tankStatus", "unknown")
}

private String computeStatus(String phase, String notReady, Integer batPct, Integer mssnM) {
    // Map phases similar to original app logic
    // "run" => cleaning
    // "charge" => charging
    // "hmMidMsn"/"hmPostMsn"/"hmUsrDock" => docking (unless battery truly dead)
    // "stop" => idle or error depending on notReady
    def status = "idle"

    switch (phase) {
        case "run":
            status = "cleaning"
            clearErrorTimers()
            break

        case "charge":
            status = "charging"
            clearErrorTimers()
            break

        case "hmMidMsn":
        case "hmPostMsn":
        case "hmUsrDock":
            status = computeDockOrDead(batPct)
            break

        case "stop":
            if (safeInt(notReady, 0) > 0) {
                status = computeErrorWithDelay()
            } else {
                status = "idle"
                clearErrorTimers()
            }
            break

        default:
            status = "idle"
            break
    }

    return status
}

private String computeDockOrDead(Integer batPct) {
    // replicate original “battery died” heuristic: if batPct hits 0 for >10 min => dead
    if (batPct != null && batPct == 0) {
        if (!state.batteryZeroStartMs || state.batteryZeroStartMs == 0L) {
            state.batteryZeroStartMs = now()
            return "docking"
        }
        def mins = ((now() - state.batteryZeroStartMs) / 60000.0).round(0) as int
        if (logEnable) log.debug "Battery at 0% for ~${mins} min"
        return (mins > 10) ? "dead" : "docking"
    } else {
        state.batteryZeroStartMs = 0L
        clearErrorTimers()
        return "docking"
    }
}

private String computeErrorWithDelay() {
    // original app waited ~5 minutes before declaring "error"
    if (!state.errorStartMs || state.errorStartMs == 0L) {
        state.errorStartMs = now()
        return state.lastStatus ?: "idle"
    }
    def mins = ((now() - state.errorStartMs) / 60000.0).round(0) as int
    if (logEnable) log.debug "Possible error for ~${mins} min"
    return (mins > 5) ? "error" : (state.lastStatus ?: "idle")
}

private void clearErrorTimers() {
    state.errorStartMs = 0L
}

private void roombaTile(String cleaning, Integer batterylevel, Integer cleaningTime) {
    def img = "roomba-stop.png"
    def msg = (cleaning ?: "idle").capitalize()

    switch(cleaning) {
        case "cleaning":
            img = "roomba-clean.png"
            break
        case "charging":
            img = "roomba-charge.png"
            break
        case "docking":
            img = "roombadock.png"
            break
        case "dead":
            img = "roomba-dead.png"
            msg = "Battery Died"
            break
        case "error":
            img = "roomba-error.png"
            break
        default:
            img = "roomba-stop.png"
            break
    }

    def url = "https://raw.githubusercontent.com/PrayerfulDrop/Hubitat/master/Roomba/support/${img}"
    def html = "<center><img width=70px height=70px vspace=5px src=${url}><br><font style='font-size:13px'>"
    if (cleaning in ["docking","cleaning"]) html += "${msg} - ${cleaningTime}min<br>Battery: ${batterylevel}%"
    else html += "${msg}<br>Battery: ${batterylevel}%"
    html += "</font></center>"

    sendIfChanged("RoombaTile", html)
    if (logEnable) log.debug "RoombaTile updated: ${msg}"
}

/* ----------------------------- Helpers ----------------------------- */

private void safeSend(String attr, def val) {
    if (val == null) return
    sendIfChanged(attr, val.toString())
}

// Only sends the event when the value is different from the current one
private void sendIfChanged(String name, def value, String unit = null) {
    if (value == null) return
    if (device.currentValue(name)?.toString() == value.toString()) return
    Map evt = [name: name, value: value]
    if (unit) evt.unit = unit
    sendEvent(evt)
}

private Integer safeInt(def v, Integer fallback) {
    try {
        if (v == null) return fallback
        return v.toString().isInteger() ? v.toString().toInteger() : fallback
    } catch (ignored) {
        return fallback
    }
}

private String fmtNow() {
    def sdf = new SimpleDateFormat("MM/dd/yyyy hh:mm:ss aa")
    return sdf.format(new Date())
}
