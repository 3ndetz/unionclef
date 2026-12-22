package adris.altoclef.mcp;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Function;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import adris.altoclef.Debug;
import adris.altoclef.Py4jEntryPoint;

/**
 * MCP server (Model Context Protocol over Streamable HTTP) hosted directly by
 * the mod. A cognitive agent (Claude) connects over the LAN
 * (http://&lt;lan-ip&gt;:port/mcp) and drives the bot through the SAME
 * Py4jEntryPoint levers — single source of truth, no py4j hop, no docker-exec.
 *
 * Transport: JSON-RPC 2.0 over a single POST endpoint (/mcp). Requests get an
 * application/json response; notifications get 202. Implements initialize,
 * tools/list, tools/call, ping. Tools are a curated set of agent levers with
 * descriptions + JSON schemas (see docs/features/AGENT_PY4J_LEVERS.md).
 *
 * The HTTP handler runs off-thread; each lever internally marshals to the
 * client thread as needed (onClientThread), so calling them here is safe.
 */
public class McpServer {

    private static final Gson GSON = new Gson();
    // Plain Gson drops null map values. Tools whose contract is an EXPLICIT absent state
    // (team = null) keep them, so MCP returns the same keys as py4j; every other tool is unchanged.
    private static final Gson GSON_NULLS = new com.google.gson.GsonBuilder().serializeNulls().create();
    private static final java.util.Set<String> KEEPS_NULLS = java.util.Set.of("getPlayerTeams", "getIntentStatus", "stopIntents");
    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final Py4jEntryPoint api;
    private final String authToken;
    private final List<Tool> tools = new ArrayList<>();
    private HttpServer http;

    private static final class Tool {
        final String name, description;
        final JsonObject inputSchema;
        final Function<JsonObject, Object> handler;
        Tool(String n, String d, JsonObject s, Function<JsonObject, Object> h) {
            name = n; description = d; inputSchema = s; handler = h;
        }
    }

    /**
     * @param authToken required as "Authorization: Bearer &lt;authToken&gt;" on every request
     *                  (TODOS.md C7.3 — this server binds 0.0.0.0 with no other access control).
     *                  Must be non-empty: an empty token would accept every request unchecked.
     */
    public McpServer(Py4jEntryPoint api, String authToken) {
        if (authToken == null || authToken.isEmpty()) {
            throw new IllegalArgumentException("McpServer requires a non-empty authToken");
        }
        this.api = api;
        this.authToken = authToken;
        registerTools();
    }

    public void start(int port) throws IOException {
        http = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        http.createContext("/mcp", this::handle);
        http.createContext("/", this::handle); // tolerate clients that POST to root
        http.setExecutor(Executors.newCachedThreadPool());
        http.start();
    }

    public void stop() {
        if (http != null) { http.stop(0); http = null; }
    }

    // ---- HTTP ----

    private void handle(HttpExchange ex) {
        try {
            ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            ex.getResponseHeaders().add("Access-Control-Allow-Headers", "*");
            ex.getResponseHeaders().add("Access-Control-Allow-Methods", "POST, GET, OPTIONS");
            String method = ex.getRequestMethod();
            if ("OPTIONS".equals(method)) { ex.sendResponseHeaders(204, -1); return; }
            if (!isAuthorized(ex)) { ex.sendResponseHeaders(401, -1); return; }
            if ("GET".equals(method)) { ex.sendResponseHeaders(405, -1); return; } // no server->client push
            if (!"POST".equals(method)) { ex.sendResponseHeaders(405, -1); return; }

            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(body);
            JsonElement respElem;
            if (parsed.isJsonArray()) {
                JsonArray out = new JsonArray();
                for (JsonElement e : parsed.getAsJsonArray()) {
                    JsonObject r = handleRpc(e.getAsJsonObject());
                    if (r != null) out.add(r);
                }
                respElem = out.size() == 0 ? null : out;
            } else {
                respElem = handleRpc(parsed.getAsJsonObject());
            }

            if (respElem == null) { ex.sendResponseHeaders(202, -1); return; } // notification(s)
            byte[] data = GSON.toJson(respElem).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, data.length);
            ex.getResponseBody().write(data);
        } catch (Exception e) {
            Debug.logInternal("MCP handler error: " + e);
            try { ex.sendResponseHeaders(500, -1); } catch (IOException ignored) {}
        } finally {
            ex.close();
        }
    }

    private boolean isAuthorized(HttpExchange ex) {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return false;
        String presented = header.substring("Bearer ".length());
        // Constant-time compare -- this is a bearer secret over an unencrypted LAN socket,
        // no reason to leak how many leading characters matched via response timing.
        return java.security.MessageDigest.isEqual(
                presented.getBytes(StandardCharsets.UTF_8), authToken.getBytes(StandardCharsets.UTF_8));
    }

    // ---- JSON-RPC ----

    private JsonObject handleRpc(JsonObject req) {
        JsonElement id = req.get("id");
        if (id == null || id.isJsonNull()) return null; // notification — no reply
        String method = req.has("method") ? req.get("method").getAsString() : "";
        try {
            JsonObject result;
            switch (method) {
                case "initialize":   result = initializeResult(); break;
                case "ping":         result = new JsonObject(); break;
                case "tools/list":   result = toolsListResult(); break;
                case "tools/call":   result = toolsCallResult(req.getAsJsonObject("params")); break;
                default:             return error(id, -32601, "Method not found: " + method);
            }
            JsonObject resp = new JsonObject();
            resp.addProperty("jsonrpc", "2.0");
            resp.add("id", id);
            resp.add("result", result);
            return resp;
        } catch (Exception e) {
            return error(id, -32603, "Internal error: " + e.getMessage());
        }
    }

    private JsonObject initializeResult() {
        JsonObject caps = new JsonObject();
        caps.add("tools", new JsonObject());
        JsonObject info = new JsonObject();
        info.addProperty("name", "unionclef");
        info.addProperty("version", "1.0.0");
        JsonObject r = new JsonObject();
        r.addProperty("protocolVersion", PROTOCOL_VERSION);
        r.add("capabilities", caps);
        r.add("serverInfo", info);
        r.addProperty("instructions",
                "Levers to drive a Minecraft bot as a cognitive agent. Loop: getGameState (see) "
                + "-> gotoXYZ/pathStatus (move) -> combat/build/menu (act). You decide strategy; "
                + "the mod executes mechanics.");
        return r;
    }

    private JsonObject toolsListResult() {
        JsonArray arr = new JsonArray();
        for (Tool t : tools) {
            JsonObject to = new JsonObject();
            to.addProperty("name", t.name);
            to.addProperty("description", t.description);
            to.add("inputSchema", t.inputSchema);
            arr.add(to);
        }
        JsonObject r = new JsonObject();
        r.add("tools", arr);
        return r;
    }

    private JsonObject toolsCallResult(JsonObject params) {
        adris.altoclef.util.agent.ElytraFlight.agentSeen();
        String name = params.get("name").getAsString();
        JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject()
                ? params.getAsJsonObject("arguments") : new JsonObject();
        for (Tool t : tools) {
            if (t.name.equals(name)) {
                boolean isError = false;
                String text;
                try {
                    Object result = t.handler.apply(args);
                    text = (KEEPS_NULLS.contains(name) ? GSON_NULLS : GSON).toJson(result);
                } catch (Exception e) {
                    isError = true;
                    text = "Tool error: " + e.getMessage();
                }
                return contentResult(text, isError);
            }
        }
        return contentResult("Unknown tool: " + name, true);
    }

    private JsonObject contentResult(String text, boolean isError) {
        JsonObject content = new JsonObject();
        content.addProperty("type", "text");
        content.addProperty("text", text);
        JsonArray arr = new JsonArray();
        arr.add(content);
        JsonObject r = new JsonObject();
        r.add("content", arr);
        r.addProperty("isError", isError);
        return r;
    }

    private JsonObject error(JsonElement id, int code, String msg) {
        JsonObject err = new JsonObject();
        err.addProperty("code", code);
        err.addProperty("message", msg);
        JsonObject resp = new JsonObject();
        resp.addProperty("jsonrpc", "2.0");
        resp.add("id", id);
        resp.add("error", err);
        return resp;
    }

    // ---- tool registry (single source: wraps Py4jEntryPoint levers) ----

    private void tool(String name, String desc, JsonObject schema, Function<JsonObject, Object> h) {
        tools.add(new Tool(name, desc, schema, h));
    }

    private void registerTools() {
        // perception
        tool("getGameState",
                "Battle perception (the agent's eyes): self(hp/maxHp/armor/pos/onGround/held/blocks), "
                + "players[](name/pos/distance/hp/sprinting), beds[](nearby beds). Read before deciding tactics. "
                + "Optional includeBeds=false skips the bed scan (81x81x17 block reads on the client thread): "
                + "same self/players, no 'beds' key, bedsIncluded=false -- for frequent self/player polling.",
                schema("includeBeds:bool?"),
                a -> a.has("includeBeds") ? api.getGameState(argBool(a, "includeBeds")) : api.getGameState());
        tool("getGameStateCost",
                "Read-only diagnostics: client-thread time spent building getGameState since launch, per path "
                + "(full = with the bed scan, noBeds) -- calls, meanMs, maxMs. reset=true zeroes it after reading.",
                schema("reset:bool"), a -> api.getGameStateCost(argBool(a, "reset")));
        tool("flyTo",
                "Elytra flight to a point: equip, take off, climb on fireworks above terrain, glide down "
                + "near it. Needs elytra + fireworks in inventory. Poll flyStatus (phase: equip/takeoff/"
                + "flying/done/failed). Optional low:true = low-level flight a few blocks over the ground; "
                + "tricks:n = n aerobatic figures on the way (rolls, candles, spirals, eights).",
                schema("x:int", "y:int", "z:int"),
                a -> api.flyTo(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"),
                        a.has("low") && a.get("low").getAsBoolean(), a.has("tricks") ? a.get("tricks").getAsInt() : 0));
        tool("camera", "Camera for recordings: perspective (int) 0 first person, 1 from behind, 2 from the front; "
                        + "hud (bool) false hides the HUD.",
                schema(), a -> api.camera(a.has("perspective") ? a.get("perspective").getAsInt() : 0,
                        !a.has("hud") || a.get("hud").getAsBoolean()));
        tool("flySettings", "Elytra steering for this client only, not saved to the shared settings file: "
                        + "solver (bool), routeSearch (bool), routePlan (bool: the searched way flown as a "
                        + "physics plan, else its corners as rings), rocketCost (number, below 0: by game mode). "
                        + "Any left out stays as it is; returns what is in force.",
                schema(), a -> api.flySettings(
                        a.has("solver") ? a.get("solver").getAsBoolean() : null,
                        a.has("routeSearch") ? a.get("routeSearch").getAsBoolean() : null,
                        a.has("routePlan") ? a.get("routePlan").getAsBoolean() : null,
                        a.has("rocketCost") ? a.get("rocketCost").getAsDouble() : null));
        tool("flyRings",
                "Elytra through rings: centres \"x,y,z;x,y,z;...\" in order, each crossed square to the way in; "
                + "lands 60 blocks past the last. flyStatus: waypoint k/n, ringMiss (blocks off centre per ring).",
                schema("points:string"), a -> api.flyRings(a.get("points").getAsString()));
        tool("flyRoute",
                "Elytra route: points \"x,z;x,z;...\" flown through without landing, landing at the last one "
                + "(a tour of places, a patrol round home). Optional low, tricks as in flyTo. Poll flyStatus "
                + "(waypoint: k/n).",
                schema("points:string"),
                a -> api.flyRoute(a.get("points").getAsString(), a.has("low") && a.get("low").getAsBoolean(),
                        a.has("tricks") ? a.get("tricks").getAsInt() : 0));
        tool("hoverFollow",
                "Creative only: fly (creative flight, no elytra) beside a player who is creative-flying; "
                + "when they stand on the ground, come down next to them. WASD by hand lets go. Poll hoverStatus.",
                schema("nick:string"), a -> api.hoverFollow(argStr(a, "nick")));
        tool("hoverTo",
                "Creative only: fly to block x,z with creative flight (no elytra, no take-off run): straight "
                + "up out of a pit, across over the ground, down onto the top surface there. Fails 'blocked' "
                + "under a roof or against a wall. WASD by hand lets go. Optional y (feet height): stop there in "
                + "the air instead of landing and stay up, a place to build from. Poll hoverStatus.",
                schema("x:int", "z:int"), a -> a.has("y")
                        ? api.hoverAt(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"))
                        : api.hoverTo(argInt(a, "x"), argInt(a, "z")));
        tool("hoverStatus", "Creative flight (wingman or hoverTo): phase (flying/landing/done/failed), reason, "
                + "gap to the slot or the point, target.", schema(),
                a -> api.hoverStatus());
        tool("flyStatus", "Current elytra flight: phase, reason, distance, rockets used.", schema(),
                a -> api.flyStatus());
        tool("recordStart", "Record the game window to <game dir>/recordings/<name>.mp4 (encoded by the ffmpeg "
                        + "named in altoclef/recorder_ffmpeg.txt, outside the game). Optional fps (int) up to 20, default 20.",
                schema("name:string"),
                a -> api.recordStart(argStr(a, "name"), a.has("fps") ? a.get("fps").getAsInt() : 20));
        tool("flightLog", "The last n ticks of elytra gliding: tick, x, y, z, vx, vy, vz, yaw, pitch, rocket "
                        + "pulling (0/1), collided (0/1). Optional n (int), default 1200.",
                schema(), a -> api.flightLog(a.has("n") ? a.get("n").getAsInt() : 1200));
        tool("recordStop", "Stop recording and finish the video file.", schema(), a -> api.recordStop());
        tool("flyStop", "Abort the elytra flight (the bot glides down on its own).", schema(),
                a -> api.flyStop());
        tool("flyFollow",
                "Fly as a wingman beside a player who is flying an elytra (take off, hold a slot to "
                + "their right, match speed); when they land, land next to them. Poll flyStatus.",
                schema("nick:string"), a -> api.flyFollow(argStr(a, "nick")));
        tool("swimToShore",
                "Get out of water: swim on the surface to the nearest dry shore within radius and climb "
                + "out. Poll swimStatus (phase: swimming/done/failed).",
                schema("radius:int"), a -> api.swimToShore(argInt(a, "radius")));
        tool("salute",
                "Fireworks show from the ground: count (1..12) colored rockets launched in a fan a few "
                + "blocks ahead, each with its own stars. Creative only. Poll saluteStatus (phase: firing/done/failed).",
                schema("count:int"), a -> api.salute(argInt(a, "count")));
        tool("saluteStatus", "Current fireworks show: phase, reason, fired, total.", schema(),
                a -> api.saluteStatus());
        tool("swimStatus", "Current swim to shore: phase, reason, distance, inWater.", schema(),
                a -> api.swimStatus());
        tool("creativeGive",
                "Creative mode only: put count of an item (e.g. 'firework_rocket', 'elytra') into free "
                + "inventory slots, like taking it from the creative tab. Optional hotbar=true: into the hotbar, "
                + "where building takes blocks from (a full hotbar's last stack moves to the inventory). "
                + "ok=false with reason otherwise.",
                schema("item:string", "count:int"), a -> a.has("hotbar") && a.get("hotbar").getAsBoolean()
                        ? api.creativeGiveHotbar(argStr(a, "item"), argInt(a, "count"))
                        : api.creativeGive(argStr(a, "item"), argInt(a, "count")));
        tool("creativeClear",
                "Creative mode only: take every stack of an item (e.g. 'red_concrete') out of the inventory, "
                + "back to the creative tab: what a build took and no longer needs. cleared = how many.",
                schema("item:string"), a -> api.creativeClear(argStr(a, "item")));
        tool("setFavoriteItem",
                "A favourite item the bot keeps in hand on the ground (e.g. 'obsidian'): after a landing it "
                + "replaces the rockets, an empty hand takes it, tidyInventory keeps it; '' clears. Optional "
                + "hold=true takes it in hand now (not in flight, a salute or a fight). Returns ok, item, "
                + "carried, held; reason when not held.",
                schema("item:string"), a -> api.setFavoriteItem(argStr(a, "item"), a.has("hold") && argBool(a, "hold")));
        tool("tidyInventory",
                "Free inventory slots until keepFree are empty. Creative: empties non-kit slots (elytra, "
                + "fireworks, paper, gunpowder and the favourite item stay). Survival: throws only junk blocks (dirt, cobble...).",
                schema("keepFree:int"), a -> api.tidyInventory(argInt(a, "keepFree")));
        tool("dropItem",
                "Leave a treasure: drop up to count of an item (e.g. 'cake', 'golden_apple') on the ground "
                + "at the bot's feet for a player to pick up. Go there first (hoverTo/gotoXYZ). Creative takes "
                + "missing items from the creative tab. Returns ok, dropped, item, pos; reason when ok=false.",
                schema("item:string", "count:int"), a -> api.dropItem(argStr(a, "item"), argInt(a, "count")));
        tool("setBuildPolicy",
                "Shared-server manners: breakOnlyNatural=true mines only dirt/grass/sand/gravel/leaves/"
                + "snow/plants (never builds); allowPlace=false never places blocks. Optional "
                + "allowBreak=false: never mine through anything at all.",
                schema("breakOnlyNatural:bool", "allowPlace:bool"),
                a -> a.has("allowBreak")
                        ? api.setBuildPolicy(argBool(a, "breakOnlyNatural"), argBool(a, "allowPlace"), argBool(a, "allowBreak"))
                        : api.setBuildPolicy(argBool(a, "breakOnlyNatural"), argBool(a, "allowPlace")));
        tool("readSigns",
                "Text of signs within radius blocks (front/back), nearest first: place names and notes "
                + "players left. Radius capped at 64.",
                schema("radius:int"), a -> api.readSigns(argInt(a, "radius")));
        tool("inventorySpace",
                "Free inventory slots + block counts by type (resource planning before bridging/building).",
                schema(), a -> api.inventorySpace());
        tool("getOpenScreen",
                "Read the open menu (title + every slot: item id / display name / count) — shop or chest.",
                schema(), a -> api.getOpenScreen());
        tool("getInventoryFull",
                "Read-only: the full player inventory -- slots 0-8 hotbar, 9-35 main, 36-39 armor, 40 offhand "
                + "(index, empty, item id, display name, count), selectedHotbar, heldItem. Same result as py4j.",
                schema(), a -> api.getInventoryFull());
        tool("getEntitiesInfo",
                "Read-only: up to `limit` nearby entities, nearest first -- name, type, distance, position "
                + "(rounded) plus exact x/y/z and blockX/Y/Z, is_item (+ item, count), is_hostile, is_mob, "
                + "health. Same result as py4j.",
                schema("limit:int"), a -> api.getEntitiesInfo(argInt(a, "limit")));
        tool("getCrosshairTarget",
                "Read-only: what the crosshair is on now -- type; for a block: block, pos, side, hitPos and "
                + "placeCell (where a block placed now would go); for an entity: entity. Same result as py4j.",
                schema(), a -> api.getCrosshairTarget());
        tool("tapKeyReceipt",
                "One press of a control (forward/back/left/right/jump/sneak/sprint/attack/use), with a receipt: "
                + "accepted (false = suppressed, the same input already pressed this tick), suppressedBy, tick, "
                + "crosshairAtCall, dispatchSeq. For attack, read getInputDispatches(dispatchSeq) after a tick "
                + "to see what vanilla's attack did with it.",
                schema("name:string"), a -> api.tapKeyReceipt(argStr(a, "name")));
        tool("tapAttackGuarded",
                "One vanilla attack press only at a named target: the crosshair must be on the entity with "
                + "targetUuid (and, with requireOtherTeam, a player of a different vanilla scoreboard team, both "
                + "teams present) at the call AND again when vanilla consumes the press; a failed check at "
                + "dispatch cancels that one attack. suppressedBy / refusedBy: notInGame, gui, cooldown, noTarget, "
                + "targetMismatch, targetChanged, teamUnknown, ally, waitingForRelease, delayed; a press vanilla "
                + "throws away (screen, world change) drops its guard (guard 'dropped', 'pressCleared'). Read "
                + "getInputDispatches(dispatchSeq) for the dispatch verdict. tapKeyReceipt stays unguarded.",
                schema("targetUuid:string", "requireOtherTeam:bool"),
                a -> api.tapAttackGuarded(argStr(a, "targetUuid"), argBool(a, "requireOtherTeam")));
        tool("getInputDispatches",
                "Read-only: vanilla's player-input attacks (a pressed attack key, ours or a human's) after "
                + "sinceSeq, oldest first: seq, tick, cooldown / refusedByCooldown (vanilla did nothing), crosshair at "
                + "dispatch (what an unrefused press attacked), vanillaReturn (true only when a block began "
                + "breaking). Automatic combat is not listed. limit <= 0 -> 64.",
                schema("sinceSeq:int", "limit:int"),
                a -> api.getInputDispatches(argInt(a, "sinceSeq"), argInt(a, "limit")));
        tool("getPlayerTeams",
                "Read-only: the tab list with each player's vanilla scoreboard team as the server sent it "
                + "(name, uuid, self, gameMode, tabName, loaded, teamState 'assigned'/'none', team {name, "
                + "displayName, color, prefix, suffix, friendlyFire, seeFriendlyInvisibles} or null, "
                + "sameTeamAsSelf true/false or null when either side has no team) plus self's team. "
                + "No inference from armour or name colour: teamState 'none' means the server sent no team, "
                + "not 'enemy'. limit = max rows (<=0 -> 64). Same result as py4j.",
                schema("limit:int"), a -> api.getPlayerTeams(argInt(a, "limit")));
        tool("getOpenScreenTooltip",
                "Read-only: the client tooltip lines of one slot of the open menu (name, lore, enchants -- "
                + "where server menus put costs and descriptions), as the game shows them on hover. "
                + "windowSlot = index from getOpenScreen; expectedSyncId = its syncId (-1 to skip). Returns "
                + "ok=false with reason 'no screen' / 'syncId changed' (menu replaced: read it again) / "
                + "'slot out of range'. Clicks nothing.",
                schema("windowSlot:int", "expectedSyncId:int"),
                a -> api.getOpenScreenTooltip(argInt(a, "windowSlot"), argInt(a, "expectedSyncId")));
        tool("getRecentChat",
                "Last n chat messages (event/error markers).",
                schema("n:int"), a -> api.getRecentChat(argInt(a, "n")));
        tool("canReach",
                "Heuristic: can we path to a cell (optionally breaking blocks)? Returns reached/pathSize/breaks/endDistance.",
                schema("x:int", "y:int", "z:int", "withBreaking:bool"),
                a -> api.canReach(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"), argBool(a, "withBreaking")));
        tool("getBlockAt",
                "Read the actual block at a world coordinate (id, name, is_air) straight from the client's "
                + "world -- ground truth for diagnosing a stuck route without guessing terrain from log lines.",
                schema("x:int", "y:int", "z:int"),
                a -> api.getBlockAt(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("getBlocksAround",
                "Every non-air block in a cube of the given radius around the bot (position/block/hardness),"
                + " radius capped at 5. A local terrain mini-map -- read it before guessing why a route stalled.",
                schema("radius:int"), a -> api.getBlocksAround(argInt(a, "radius")));
        tool("getSurfaceMap",
                "Top-down surface map around the bot: for each (dx,dz) column within radius, the highest"
                + " non-air block's height and hardness relative to the bot's feet. Radius capped at 6.",
                schema("radius:int"), a -> api.getSurfaceMap(argInt(a, "radius")));

        // movement
        tool("gotoXYZ",
                "Navigate to a world coordinate via the tungsten pathfinder (walk/parkour/bridge). "
                + "Fire-and-poll: then call pathStatus repeatedly until arrived.",
                schema("x:int", "y:int", "z:int"),
                a -> api.gotoXYZ(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("gotoCell",
                "Walk until standing IN block cell x,y,z (the FEET cell, slab-aware, body settled). Giving the "
                + "block to stand ON (a slab, the floor) is normalized to the cell above it, as the game "
                + "counts feet; the reply has requested, goal and normalized. "
                + "unlike gotoXYZ's 'within 2 blocks'. Same movement engine. Poll pathStatus: arrived = "
                + "inCell, settled and the navigator done; lastPlanComplete=false means the planner only found a route ending "
                + "near the cell (lastPlanEndDistance).",
                schema("x:int", "y:int", "z:int"),
                a -> api.gotoCell(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("canReachAny",
                "Without moving: which of up to 8 candidate FEET cells ('x,y,z' strings; a block to stand ON is "
                + "normalized to the cell above, per result goal/normalized) can the body stand "
                + "in? Per candidate found/reached/endDistance/pathSize/breaks, and best = the reached one "
                + "with the shortest route (null if none). budgetMs per candidate (100-1500, 0 = 600).",
                schema("candidates:strarray", "withBreaking:bool", "budgetMs:int"),
                a -> api.canReachAny(strList(a, "candidates"), argBool(a, "withBreaking"), argInt(a, "budgetMs")));
        tool("placeTargetsDiagnostic",
                "Read-only, from where the body stands now: can each target cell ('x,y,z', max 16) take a block, "
                + "and why not? Per cell: verdict (placeable | occupied_by_block | entity_in_cell (self marked) | "
                + "no_support | interactable_face_needs_sneak (only faces on beds/doors/containers) | out_of_reach | "
                + "occluded | back_faces_only), entities in the cell, and every support face with facing, distance, "
                + "inReach, the vanilla ray result (clear or what it hits) and interactable. Uses the same ray a "
                + "click would; aims and clicks nothing.",
                schema("cells:strarray"), a -> api.placeTargetsDiagnostic(strList(a, "cells")));
        tool("getOriginStatus",
                "Read-only: the feet cell and the ways out of it -- standable, exits north/south/east/west "
                + "(walk | step_up | drop | blocked) and up (open | blocked), enclosed = no way out without "
                + "breaking or building. Tells 'boxed in' from 'no route'.",
                schema(), a -> api.getOriginStatus());
        tool("getEntitiesInfo",
                "List loaded non-player entities nearest first, including numeric ids as strings, positions, "
                + "types and distances. A limit of zero returns all. Use the id while the entity is loaded.",
                schema("limit:int"), a -> api.getEntitiesInfo(argInt(a, "limit")));
        tool("followEntity",
                "Follow a loaded non-player entity by id from getEntitiesInfo. Stops when it unloads. "
                + "Use a radius in blocks, or zero for two blocks. Returns ok or a reason. Poll followStatus.",
                schema("id:int", "radius:number"),
                a -> api.followEntity(argInt(a, "id"), a.has("radius") ? a.get("radius").getAsDouble() : 0));
        tool("followPlayer",
                "Follow a player by name (movement only, never attacks) with the engine built for moving "
                + "targets, the same as the in-game @follow: re-aims at the player's live position, holds "
                + "within radius blocks (<= 0: 2). Runs until followStop. Prefer this to repeated gotoXYZ "
                + "on a moving player. Poll followStatus.",
                schema("name:string", "radius:number"),
                a -> api.followPlayer(argStr(a, "name"), a.has("radius") ? a.get("radius").getAsDouble() : 0));
        tool("getSelfPose",
                "Read-only, light: the body's exact pose -- x/y/z unrounded, yaw/pitch in degrees (vanilla: "
                + "yaw 0 = +Z south, 90 = -X west, 180 = -Z north, -90 = +X east), onGround, velocity "
                + "vx/vy/vz and speed, key binding states (the mod's own holds may read false: confirm "
                + "movement by speed/position), inLava/inWater/onFire/fireTicks (hazard contact now), and navActive/walker/executor/userTask = what else drives "
                + "the body (any can turn the yaw during holdKey: stopPathing first). Check an aim before "
                + "acting and a settled position after, without reading getGameState.",
                schema(), a -> api.getSelfPose());
        tool("followStatus",
                "Read active, target, radius, seen, distance (-1 unseen) and the id for direct entity tracking.",
                schema(), a -> api.followStatus());
        tool("followStop", "Stop following.", schema(), a -> api.followStop());
        tool("getLastPlan",
                "Read-only: the last route the navigator applied -- goal, end, complete, its waypoints "
                + "(x,y,z with +phys/+break/+place flags, max 128) and outcome. For explaining a route.",
                schema(), a -> api.getLastPlan());
        tool("getIntentStatus",
                "Read-only: the follow / flee / combat intents carried now -- legacyAttack / legacyAvoid (names "
                + "marked by attackPlayer / avoidPlayer, 30 s timers not yet run out), punkActive/punkTarget "
                + "(tungsten combat), followActive/followTarget, userTask, taskChain (null when none). "
                + "Navigation is in pathStatus.",
                schema(), a -> api.getIntentStatus());
        tool("stopIntents",
                "Drop every follow / flee / combat intent and nothing else: attackPlayer/avoidPlayer marks expire, "
                + "the combat engine and follow engines stop. Navigation and other tasks are untouched (that is "
                + "stopPathing). Returns before/after snapshots; read getIntentStatus later to confirm.",
                schema(), a -> api.stopIntents());
        tool("pathStatus",
                "Poll the current navigation: busy/pos/distance-to-goal/arrived(<1.5). Loop after gotoXYZ until arrived.",
                schema(), a -> api.pathStatus());
        tool("gotoFar",
                "Navigate toward a FAR target with a receding horizon (huge goals freeze the pathfinder). "
                + "Advances one segment (<= horizon blocks) toward the target. Loop: gotoFar -> pathStatus "
                + "until arrived -> gotoFar, until finalSegment=true.",
                schema("x:int", "y:int", "z:int", "horizon:int"),
                a -> api.gotoFar(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"), argInt(a, "horizon")));
        tool("stopPathing",
                "Stop all navigation and tasks (tungsten ;stop + altoclef @stop).",
                schema(), a -> api.stopPathing());
        tool("setTungstenPathing",
                "Toggle routing altoclef/shredder navigation through tungsten's physics (useTungsten + "
                + "experimentalPathfinding). On = @goto/@get/@gamer delegate qualifying segments to tungsten.",
                schema("on:bool"), a -> api.setTungstenPathing(argBool(a, "on")));
        tool("pathingMode", "Read the current pathing-delegation flags.", schema(), a -> api.pathingMode());
        tool("bridgeTo",
                "Godbridge toward a target coordinate (continuous pave-ahead). Needs a block in hand (selectHotbar first).",
                schema("x:int", "y:int", "z:int"),
                a -> booleanMap(api.bridgeTo(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"))));

        // combat
        tool("mouseClick",
                "Click the mouse: 'left' (attack), 'right' (use), 'middle'. Anti-cheat-safe input pipeline.",
                schema("button:string"), a -> api.mouseClick(argStr(a, "button")));
        tool("shootArrowAt",
                "Shoot a bow at a player with computed ballistic trajectory + target lead.",
                schema("player:string"), a -> booleanMap(api.shootArrowAt(argStr(a, "player"))));
        tool("shieldBlock",
                "Raise the shield for N ticks (blocks arrows/hits).",
                schema("ticks:int"), a -> booleanMap(api.shieldBlock(argInt(a, "ticks"))));
        tool("punk",
                "Hunt one player by name via the tungsten combat engine (A* approach + melee aura).",
                schema("name:string"), a -> api.punk(argStr(a, "name")));
        tool("punkAny",
                "Multi-target hunt: attack the NEAREST player in `allow` (empty = any player), never hitting "
                + "anyone in `avoid`. Auto re-targets. You pick who to fight; the mod executes.",
                schema("allow:strarray", "avoid:strarray"),
                a -> api.punkAny(strList(a, "allow"), strList(a, "avoid")));
        tool("punkAvoid",
                "Update the avoid-list mid-fight (never hit these players).",
                schema("avoid:strarray"), a -> api.punkAvoid(strList(a, "avoid")));
        tool("punkStop", "Stop the tungsten combat engine.", schema(), a -> api.punkStop());
        tool("punkStatus", "Combat status: active + the player currently being fought (null if none).",
                schema(), a -> api.punkStatus());
        tool("runAwayPlayer",
                "Flee a player, keeping at least `distance` blocks (min 3). Mirror of punk — tungsten paths to "
                + "the safest reachable point AWAY from the threat and never backs off into the void. Stops any punk.",
                schema("name:string", "distance:int"),
                a -> api.runAwayPlayer(argStr(a, "name"), argInt(a, "distance")));
        tool("runAwayStop", "Stop fleeing.", schema(), a -> api.runAwayStop());
        tool("runAwayStatus", "Flee status: active + the threat currently tracked (null if none).",
                schema(), a -> api.runAwayStatus());

        // building + WorldEdit
        tool("placeBlockAt",
                "Place a block at a cell (aims at a supporting face, interactBlock). Must be within reach; equip a block first.",
                schema("x:int", "y:int", "z:int"),
                a -> api.placeBlockAt(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("select",
                "Set a WorldEdit region (inclusive corners, any order). Shows a yellow selection box.",
                schema("x1:int", "y1:int", "z1:int", "x2:int", "y2:int", "z2:int"),
                a -> api.select(argInt(a, "x1"), argInt(a, "y1"), argInt(a, "z1"),
                                argInt(a, "x2"), argInt(a, "y2"), argInt(a, "z2")));
        tool("clearSelection", "Clear the WorldEdit selection.", schema(), a -> api.clearSelection());
        tool("fillSelection",
                "//set — queue the selection to be filled with a block (bottom-up). Placement is a TICK-DRIVEN "
                + "QUEUE at the human rate (one block per 4 ticks), so this returns immediately with queued=N: "
                + "poll buildQueue() for progress. Equips the named block from the hotbar per cell.",
                schema("block:string"), a -> api.fillSelection(argStr(a, "block")));
        tool("buildQueue",
                "Progress of the build queue that //set, //walls, //hollow, //cyl, //sphere, //replace and "
                + "buildBlocks feed: queued / placed / already / deferred (cells out of reach — walk closer with "
                + "gotoXYZ and re-issue for those) / done.",
                schema(), a -> api.buildQueue());
        tool("setBuilderWalks",
                "Who moves the bot while it builds. ON (default): the build queue walks itself to a position each "
                + "cell is placeable from, so it can reach a column top or a wall's far side. OFF: it places only "
                + "what is visible from where it stands and returns the rest in buildQueue().deferred for you to "
                + "reposition for yourself.",
                schema("on:bool"), a -> api.setBuilderWalks(argBool(a, "on")));
        tool("buildQueueClear",
                "Drop whatever the build queue still owes (wrong selection, changed plan).",
                schema(), a -> api.buildQueueClear());
        tool("wallsSelection",
                "//walls — fill only the 4 vertical walls of the selection (hollow interior).",
                schema("block:string"), a -> api.wallsSelection(argStr(a, "block")));
        tool("hollowSelection",
                "//hollow — fill the 6-face SHELL of the selection (walls + floor + ceiling), interior open.",
                schema("block:string"), a -> api.hollowSelection(argStr(a, "block")));
        tool("cylSelection",
                "//cyl — fill the solid cylinder inscribed in the selection (circle in XZ that fits the box, all Y).",
                schema("block:string"), a -> api.cylSelection(argStr(a, "block")));
        tool("sphereSelection",
                "//sphere — fill the solid sphere/ellipsoid inscribed in the selection (radii = the 3 half-extents).",
                schema("block:string"), a -> api.sphereSelection(argStr(a, "block")));
        tool("mineBlock",
                "Mine the block at (x,y,z) if in reach (tungsten break queue: tool equip + protection "
                + "+ gravity re-mine apply). Poll mineStatus; reposition (gotoXYZ) for out-of-reach.",
                schema("x:int", "y:int", "z:int"),
                a -> api.mineBlocks(java.util.List.of(java.util.List.of(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")))));
        tool("mineStatus",
                "Poll the break queue: {mining, remaining}. mining=false && remaining=0 -> done.",
                schema(), a -> api.mineStatus());
        tool("cleanupScaffold",
                "Mine out the tungsten NAV scaffolding (pillar-up / bridge blocks it placed to reach a "
                + "goal) — the garbage around a build. Top-down, finite, can't loop. Poll mineStatus; "
                + "reposition (gotoXYZ) for out-of-reach.",
                schema(), a -> api.cleanupScaffold());
        tool("copySelection",
                "//copy — snapshot the non-air blocks of the selection into a clipboard (offsets from min).",
                schema(), a -> api.copySelection());
        tool("pasteClipboard",
                "//paste — place the clipboard at the player's block position. Poll buildBlocks-style remaining.",
                schema(), a -> api.pasteClipboard());
        tool("selectionSize",
                "//size — the selection's min/max/size/volume and clipboard count.",
                schema(), a -> api.selectionSize());
        tool("undoLast",
                "//undo — restore the last snapshot (auto-taken before set/replace/walls/hollow/cyl/sphere): "
                + "breaks the region then rebuilds the snapshot. Poll undoStatus.",
                schema(), a -> api.undoLast());
        tool("undoStatus",
                "Poll //undo: phase breaking -> placing -> done.",
                schema(), a -> api.undoStatus());
        tool("loadSchem",
                "//schem load — read a .schem/.schematic/.litematic from <gamedir>/schematics/ and BUILD it "
                + "anchored at the player (via buildBlocks). Download real ones from minecraft-schematics.com.",
                schema("name:string"), a -> api.loadSchem(argStr(a, "name")));
        tool("replaceSelection",
                "//replace — swap every selection cell that is `from` (or \"*\"/\"any\" = any non-air) for "
                + "`to`. Two phases: breaks the matching cells, then poll replaceStatus which places `to`. "
                + "Real survival placement. Reposition (gotoXYZ) if remaining stalls out of reach.",
                schema("from:string", "to:string"),
                a -> api.replaceSelection(argStr(a, "from"), argStr(a, "to")));
        tool("replaceStatus",
                "Poll //replace: phase = breaking -> placing -> done, with placed/remaining counts.",
                schema(), a -> api.replaceStatus());
        tool("buildBlocks",
                "Schematic placement: blocks = JSON array of [x,y,z,name] (world coords), placed bottom-up "
                + "in reach. Reposition (gotoXYZ) for `remaining`, call again. Parse a schematic into this "
                + "list; build-order + material sourcing are the agent's job.",
                schema("blocks:string"),
                a -> {
                    try {
                        com.google.gson.JsonArray arr = com.google.gson.JsonParser
                                .parseString(argStr(a, "blocks")).getAsJsonArray();
                        java.util.List<Object> blocks = new java.util.ArrayList<>();
                        for (com.google.gson.JsonElement e : arr) {
                            com.google.gson.JsonArray b = e.getAsJsonArray();
                            blocks.add(java.util.List.of(b.get(0).getAsInt(), b.get(1).getAsInt(),
                                    b.get(2).getAsInt(), b.get(3).getAsString()));
                        }
                        return api.buildBlocks(blocks);
                    } catch (Exception ex) {
                        return java.util.Map.of("ok", false, "reason", "bad blocks JSON: " + ex.getMessage());
                    }
                });
        tool("buildDefenseAround",
                "Box a cell with a protective shell (sides + roof) — e.g. defend a bed. Covers reachable cells; "
                + "reposition for the rest.",
                schema("x:int", "y:int", "z:int"),
                a -> api.buildDefenseAround(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("canBreakBlock",
                "Predict whether the mod is allowed to mine a cell (protection policy: deny-list/zones, "
                + "claims, altoclef break-avoiders). Check before mining.",
                schema("x:int", "y:int", "z:int"),
                a -> booleanMap(api.canBreakBlock(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"))));
        tool("canPlaceBlock",
                "Predict whether the mod is allowed to place at a cell (protection policy + replaceable). "
                + "Returns canPlace/policyAllows/replaceable. Check before building.",
                schema("x:int", "y:int", "z:int"),
                a -> api.canPlaceBlock(argInt(a, "x"), argInt(a, "y"), argInt(a, "z")));
        tool("markProtectedArea",
                "Mark a claim/private the mod must NOT build or mine in — a cube of radius r around (x,y,z). "
                + "The bot then routes and builds around it (claim convention).",
                schema("x:int", "y:int", "z:int", "r:int"),
                a -> api.markProtectedArea(argInt(a, "x"), argInt(a, "y"), argInt(a, "z"), argInt(a, "r")));
        tool("clearProtectedAreas",
                "Clear all runtime protected areas (place + break deny zones).",
                schema(), a -> api.clearProtectedAreas());

        // menus / shop / hotbar
        tool("selectHotbar", "Select hotbar slot 0-8.", schema("slot:int"),
                a -> booleanMap(api.selectHotbar(argInt(a, "slot"))));
        tool("takePersonalCraft",
                "Shift-click the personal 2x2 result if it still matches expectedId (e.g. minecraft:stick). "
                + "May take several recipes. Returns local item gain and player age. Check server receipt.",
                schema("expectedId:string"), a -> api.takePersonalCraft(argStr(a, "expectedId")));
        tool("clickMenuByName",
                "Click a menu slot by item display name (shop purchase / hub navigation). names = candidate labels "
                + "(first match wins), button 0=left/1=right, action e.g. 'PICKUP', timeoutMs to retry the menu read.",
                schema("names:strarray", "button:int", "action:string", "timeoutMs:int"),
                a -> {
                    List<String> ns = new ArrayList<>();
                    for (JsonElement e : a.getAsJsonArray("names")) ns.add(e.getAsString());
                    return intMap(api.clickMenuByName(ns, argInt(a, "button"), argStr(a, "action"), argInt(a, "timeoutMs")));
                });

        // commands / chat
        tool("ExecuteCommand",
                "Run an altoclef command (e.g. '@goto 10 64 20', '@get log 3', '@game', '@stop').",
                schema("cmd:string"), a -> { api.ExecuteCommand(argStr(a, "cmd")); return okMap(); });
        tool("ChatMessage",
                "Send chat / a tungsten command (';goto x y z', ';bridge', ';stop') or plain chat text.",
                schema("msg:string"), a -> { api.ChatMessage(argStr(a, "msg")); return okMap(); });
        tool("ConnectToServer",
                "Connect to a Minecraft server by address (e.g. 'mc.example.top' or 'test-server').",
                schema("ip:string"), a -> { api.ConnectToServer(argStr(a, "ip")); return okMap(); });
        tool("inGame", "Whether the bot is currently in a world (bool).", schema(),
                a -> booleanMap(api.inGame()));
    }

    // ---- helpers ----

    private static java.util.Map<String, Object> okMap() {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("ok", true);
        return m;
    }
    private static java.util.Map<String, Object> booleanMap(boolean b) {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("ok", b);
        return m;
    }
    private static java.util.Map<String, Object> intMap(int v) {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("result", v);
        return m;
    }

    private static int argInt(JsonObject a, String k) { return a.get(k).getAsInt(); }
    private static String argStr(JsonObject a, String k) { return a.get(k).getAsString(); }
    private static boolean argBool(JsonObject a, String k) { return a.get(k).getAsBoolean(); }
    private static List<String> strList(JsonObject a, String k) {
        List<String> out = new ArrayList<>();
        if (a.has(k) && a.get(k).isJsonArray()) for (JsonElement e : a.getAsJsonArray(k)) out.add(e.getAsString());
        return out;
    }

    /** Build a JSON-Schema object from "name:type" pairs (int/string/bool/strarray); a type
     *  ending in '?' ("includeBeds:bool?") is optional, i.e. left out of "required". */
    private static JsonObject schema(String... pairs) {
        JsonObject props = new JsonObject();
        JsonArray required = new JsonArray();
        for (String p : pairs) {
            String[] kv = p.split(":");
            boolean optional = kv[1].endsWith("?");
            if (optional) kv[1] = kv[1].substring(0, kv[1].length() - 1);
            JsonObject prop = new JsonObject();
            switch (kv[1]) {
                case "int":    prop.addProperty("type", "integer"); break;
                case "bool":   prop.addProperty("type", "boolean"); break;
                case "number": prop.addProperty("type", "number"); break;
                case "strarray":
                    prop.addProperty("type", "array");
                    JsonObject items = new JsonObject();
                    items.addProperty("type", "string");
                    prop.add("items", items);
                    break;
                default:       prop.addProperty("type", "string");
            }
            props.add(kv[0], prop);
            if (!optional) required.add(kv[0]);
        }
        JsonObject s = new JsonObject();
        s.addProperty("type", "object");
        s.add("properties", props);
        s.add("required", required);
        return s;
    }
}
