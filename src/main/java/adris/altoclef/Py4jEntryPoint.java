package adris.altoclef;

import adris.altoclef.control.Nav;
import adris.altoclef.butler.WhisperChecker;
import adris.altoclef.tasks.entity.AbstractKillEntityTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasks.multiplayer.GestureTask;
import adris.altoclef.tasks.speedrun.WaitForDragonAndPearlTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.threats.PlayerThreat;
import adris.altoclef.ui.MessagePriority;
import adris.altoclef.util.agent.AgentState;
import adris.altoclef.util.agent.AgentActionButtons;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.agent.Pipeline;
import kaptainwutax.tungsten.path.movements.Rotation;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import py4j.Py4JException;

import static adris.altoclef.util.helpers.LookHelper.getLookingProbability;

public class Py4jEntryPoint {
    AltoClef _mod;
    PythonCallback _cb;
    // Ring buffer of recent chat lines this client saw — lets external control (e.g. the Telegram
    // `/switch local` bridge) PULL chat over py4j via getRecentChat(), with no log file needed.
    // 300 lines is less than ONE scenario of verbose tungsten logging, so an error early in a
    // run was evicted long before any test read the ring.
    private static final int CHAT_LOG_MAX = 2000;
    // STATIC, one ring for every instance: AltoClef builds this class twice at start-up (once on
    // init, again when the settings load), the MCP server keeps the first, chat is recorded into
    // the second -- an agent over MCP saw an empty chat and answered nobody.
    private static final java.util.concurrent.ConcurrentLinkedDeque<String> _chatLog = new java.util.concurrent.ConcurrentLinkedDeque<>();
    Executor _executor;
    public static String last_talking_player = "";

    // Bounded, drop-on-overflow executor for the VOICE hot path. Simple Voice Chat fires
    // ~50 packets/sec PER speaking player (~150-200/sec with several speakers). The old path
    // submitted each packet (holding its audio byte[]) to the UNBOUNDED main worker pool AND
    // did a synchronous py4j round-trip per task → the producer outran the consumer, the queue
    // + retained byte[]s grew without bound, the 1G heap OOM'd and the whole JVM (incl. the
    // py4j gateway on 25333) died. A single-thread / 32-slot / DiscardOldest pool caps memory
    // and simply drops stale audio under load — STT only needs a steady stream, not every frame.
    private final java.util.concurrent.ThreadPoolExecutor _voiceExecutor =
            new java.util.concurrent.ThreadPoolExecutor(
                    1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(32),
                    r -> { Thread t = new Thread(r, "py4j-voice"); t.setDaemon(true); return t; },
                    new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());

    public Py4jEntryPoint(AltoClef mod) {
        _mod = mod;
        resetValues();
        _executor = Util.getMainWorkerExecutor();
    }

    public void onVoiceFeed(String playerName, byte[] audio) {
        // Use the CACHED callback flag — NO py4j round-trip on the hot path (round-tripping
        // IsCallbackServerStarted per packet halved throughput and fed the OOM). Bounded
        // executor drops stale audio under load instead of growing the heap. The flag is kept
        // fresh by the periodic callbacks (chat/server-info) that call IsCallbackServerStarted.
        if (!callbackstarted) return;
        try {
            _voiceExecutor.execute(() -> {
                try { _cb.onVoiceFeed(playerName, audio); }
                catch (Throwable e) { /* never let one packet's failure kill the loop */ }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // queue saturated → drop this packet (acceptable under heavy voice)
        }
    }

    private void executeInNetworkThread(Runnable task) {
        try {
            _executor.execute(() -> {
                try {
                    task.run();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private <T> T executeInNetworkThread(Callable<T> task) {
        try {
            FutureTask<T> futureTask = new FutureTask<>(task);
            try {
                _executor.execute(futureTask);
            } catch (Exception e) {
                e.printStackTrace();
            }
            try {
                return futureTask.get();
            } catch (InterruptedException | ExecutionException e) {
                e.printStackTrace();
                return null;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public void resetValues() {
        CentralGameInfoDict.put("server", "universal");
        CentralGameInfoDict.put("serverMode", "survival");
        CentralGameInfoDict.put("chatType", "lobby");
    }

    public void setPerspective(int perspectiveNum) {
        Perspective perspective = Perspective.FIRST_PERSON;
        switch (perspectiveNum) {
            case 0:
                perspective = Perspective.FIRST_PERSON;
                break;
            case 1:
                perspective = Perspective.THIRD_PERSON_BACK;
                break;
            case 2:
                perspective = Perspective.THIRD_PERSON_FRONT;
                break;
            default:
                Debug.logMessage("Unknown perspective requested: " + perspectiveNum);
        }
        MinecraftClient.getInstance().options.setPerspective(perspective);
    }

    public boolean hasActiveTask() {
        if (!(AltoClef.inGame() && _mod.getPlayer() != null && _mod.getWorld() != null))
            return false;
        Task task = _mod.getUserTaskChain().getCurrentTask();

        if (task instanceof AbstractKillEntityTask || hasBaritoneGoal() || isTungstenActive()
                || kaptainwutax.tungsten.task.FastNavigator.isActive()
                || kaptainwutax.tungsten.task.BlockPathWalker.isRunning())
            return true;

        // ⛔ LIVE-REPRODUCED 2026-09-04 on uctest-gamer-server: "no task at all" (an empty user
        // task chain, StatusCommand's "No tasks currently running.") does not match ANY of the
        // instanceof checks below -- null is not an IdleTask, a GestureTask, or anything else --
        // so the old `!(...)` fell through to true, reporting busy forever after a clean @stop
        // with nothing running and the body not moving. pathStatus's "busy" field (an MCP client's
        // only way to know whether the bot is free to take a new command) was stuck true
        // permanently in exactly the state it exists to detect the absence of.
        return task != null && !(task instanceof IdleTask || task instanceof GestureTask
                || task instanceof WaitForDragonAndPearlTask
                || (task.toString() != null && !task.toString().isBlank() &&
                        task.toString().toLowerCase().contains("wait")));
    }

    public boolean isTungstenActive() {
        try {
            return kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.active.get()
                    || (kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR != null
                        && kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR.isRunning());
        } catch (Exception e) {
            return false;
        }
    }

    public byte[] getScreenshot() {
        //#if MC >= 12111
        //$$ // 1.21.11: takeScreenshot is async (Consumer<NativeImage>) and NativeImage.getBytes() is gone.
        //$$ // Encode PNG via NativeImage.writeTo(Path) (MC's native encoder) into a temp file, read it back, delete.
        //$$ CompletableFuture<byte[]> future = new CompletableFuture<>();
        //$$ MinecraftClient.getInstance().execute(() -> {
        //$$     try {
        //$$         Framebuffer buffer = MinecraftClient.getInstance().getFramebuffer();
        //$$         ScreenshotRecorder.takeScreenshot(buffer, (img) -> {
        //$$             try {
        //$$                 java.nio.file.Path tmp = java.nio.file.Files.createTempFile("uclef_shot", ".png");
        //$$                 img.writeTo(tmp);
        //$$                 byte[] data = java.nio.file.Files.readAllBytes(tmp);
        //$$                 java.nio.file.Files.deleteIfExists(tmp);
        //$$                 future.complete(data);
        //$$             } catch (Exception e) {
        //$$                 future.completeExceptionally(e);
        //$$             } finally {
        //$$                 img.close();
        //$$             }
        //$$         });
        //$$     } catch (Exception e) {
        //$$         future.completeExceptionally(e);
        //$$     }
        //$$ });
        //$$ try {
        //$$     return future.get(5, TimeUnit.SECONDS);
        //$$ } catch (Exception e) {
        //$$     Debug.logInternal("Error taking screenshot: " + e.getMessage());
        //$$     return null;
        //$$ }
        //#else
        try {
            AtomicReference<NativeImage> screenshot = new AtomicReference<>();
            CompletableFuture<Void> future = new CompletableFuture<>();

            MinecraftClient.getInstance().execute(() -> {
                try {
                    Framebuffer buffer = MinecraftClient.getInstance().getFramebuffer();
                    screenshot.set(ScreenshotRecorder.takeScreenshot(buffer));
                    future.complete(null);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                    Debug.logInternal("Error taking screenshot: " + e.getMessage());
                }
            });

            try {
                future.get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                Debug.logInternal("Timeout or error waiting for screenshot: " + e.getMessage());
                return null;
            }

            if (screenshot.get() == null) {
                Debug.logInternal("Screenshot is null");
                return null;
            }

            NativeImage img = screenshot.get();
            try {
                return img.getBytes();
            } finally {
                img.close();
            }
        } catch (Exception e) {
            Debug.logInternal("Error taking screenshot: " + e.getMessage());
        }
        return null;
        //#endif
    }

    public String getPipelineDescription() {
        return Objects.requireNonNullElse(AltoClef.getPipeline(), Pipeline.None).getDescription();
    }

    /**
     * Whether the task RUNNER is switched on, and what it last reported.
     *
     * <p>⛔ WHY THIS EXISTS. {@link #getTaskChainString()} reads
     * {@code TaskRunner.cachedCurrentTaskChain}, and {@code TaskRunner.tick()} opens with
     * {@code if (!active) return;} -- BEFORE that cache is ever written. So its "No tasks. Time to
     * add new!" means either "there is no task" or "there is one, the runner is off and has never
     * ticked", and nothing downstream can tell those apart. A whole diagnosis of the mine_stone
     * failure was written on the first reading before this was noticed, and checklist rule 2
     * records an earlier case where three independent witnesses agreed on a conclusion that was
     * wrong for exactly this reason -- the runner was switched off.
     *
     * <p>Returns {@code active=<bool> report=<the runner's own statusReport>}.
     */
    public String taskRunnerState() {
        try {
            var r = _mod.getTaskRunner();
            return "active=" + r.isActive() + " report=" + r.statusReport
                    + " lastDisableBy=" + adris.altoclef.tasksystem.TaskRunner.lastDisableCaller;
        } catch (Exception e) {
            return "active=? report=" + e;
        }
    }

    /** Describe the active pipeline and its current tasks in execution order.
     * A missing snapshot is different from an idle runner. */
    public String getTaskChainString() {
        // BlockStateInterface.java:72-74 reads client-owned state on the
        // client thread. TaskChain clears and refills its ArrayList each tick.
        // Reading it concurrently lost the transition to food in hillB.
        return onClientThread(this::describeTaskChain, "Task snapshot unavailable");
    }

    private String describeTaskChain() {
        var chain = _mod.getTaskRunner().getCurrentTaskChain();
        var out = new StringBuilder("Selected pipeline ").append(getPipelineDescription())
                .append(" Current game tasks: ");
        if (chain == null || chain.getTasks().isEmpty()) return out.append("No tasks. Time to add new!").toString();
        out.append("Current task list (").append(chain.getName()).append(" task chain)\n");
        int i = 0;
        for (Task task : chain.getTasks()) {
            if (i > 0) out.append('\n');
            if (i == 0) out.append("1. Main task: ");
            else if (i == 1) out.append("1.1. Subtasks: ");
            else out.append(" ->\n1.1.").append(i - 2).append(". ");
            String description = task.toString();
            if (i >= 2 && description.length() >= 200) out.append(description, 0, 195).append("...");
            else out.append(description);
            i++;
        }
        return out.toString();
    }

    /**
     * Which task chain owns this tick, and what every chain bid for it.
     *
     * <p>Call this when the bot is idle but a task was set: it distinguishes "the runner is off",
     * "no chain wants the tick" and "a chain is running but has no tasks", which
     * {@code getTaskChainString} reports identically as "No tasks".
     */
    public String getRunnerStatus() {
        try {
            return _mod.getTaskRunner().describeChains();
        } catch (Exception e) {
            return "error: " + e;
        }
    }

    /**
     * How many log blocks sit within {@code radius} of the player.
     *
     * <p>For the bench, so a run can be started somewhere the bot actually CAN work. Measured: the
     * same build reached its first log in 21 seconds on one patch of ground and never on another
     * 300 blocks away, because one was forest and the other was not -- so "time to first log" was
     * measuring the biome rather than the bot. One call instead of a grid of py4j round trips.
     *
     * @return the count, or -1 when there is no world to look at
     */
    public int countLogsNear(int radius) {
        try {
            if (!AltoClef.inGame() || _mod.getWorld() == null || _mod.getPlayer() == null) return -1;
            net.minecraft.util.math.BlockPos me = _mod.getPlayer().getBlockPos();
            int found = 0;
            for (int dx = -radius; dx <= radius; dx += 2) {
                for (int dz = -radius; dz <= radius; dz += 2) {
                    for (int dy = -8; dy <= 24; dy += 2) {
                        net.minecraft.util.math.BlockPos p = me.add(dx, dy, dz);
                        if (!_mod.getWorld().isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
                        if (_mod.getWorld().getBlockState(p).isIn(net.minecraft.registry.tag.BlockTags.LOGS)) {
                            found++;
                        }
                    }
                }
            }
            return found;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Stacks of every live thread, returned as text.
     *
     * <p>Because a JVM signal dump could not be got out of this container: kill -3 runs without
     * error and the output never reaches either the container log or the client's own 24 MB
     * latest.log. This goes through our own code and comes back through py4j, so nothing in the
     * image or the log rotation can swallow it. Intended for the moment the bench's watcher
     * reports a freeze -- every counter delta zero while the bot stays in game and busy.
     *
     * @param filter only threads whose name contains this (empty for all)
     */
    public String threadDump(String filter) {
        // ⛔ THE FILTER IS A LIST, IN PRIORITY ORDER, BECAUSE ONE NAME CAPTURED THE WRONG THREADS.
        //
        // This took a single substring, and gamer_smoke asked it for "Render". So every stall
        // capture in the repo holds four render threads and NOTHING ELSE -- and the question a
        // navigation stall actually poses is what the PATHFINDER is doing. Today that absence was
        // briefly read as "no search was running", which the dump cannot support: the search thread
        // was never eligible to appear in it.
        //
        // Callers truncate the result, so ORDER decides what survives: parts are emitted in the
        // order given, which lets a caller put the nav threads ahead of a dozen chunk-render ones.
        StringBuilder sb = new StringBuilder();
        try {
            Map<Thread, StackTraceElement[]> all = Thread.getAllStackTraces();
            java.util.Set<Thread> seen = new java.util.HashSet<>();
            String[] parts = (filter == null || filter.isEmpty())
                    ? new String[]{""} : filter.split(",");
            for (String raw : parts) {
                String part = raw.trim();
                for (Map.Entry<Thread, StackTraceElement[]> e : all.entrySet()) {
                    Thread t = e.getKey();
                    if (!part.isEmpty() && !t.getName().contains(part)) continue;
                    if (!seen.add(t)) continue;
                    sb.append('"').append(t.getName()).append("\" ").append(t.getState()).append(System.lineSeparator());
                    StackTraceElement[] st = e.getValue();
                    for (int i = 0; i < Math.min(st.length, 18); i++) {
                        sb.append("    at ").append(st[i]).append(System.lineSeparator());
                    }
                }
            }
        } catch (Exception ex) {
            sb.append("error: ").append(ex);
        }
        return sb.toString();
    }

    public String getGroundBlock() {
        if (AltoClef.inGame() && _mod.getPlayer() != null && _mod.getWorld() != null) {
            // Get the block below the player
            try {
                net.minecraft.util.math.BlockPos playerPos = _mod.getPlayer().getBlockPos();
                net.minecraft.util.math.BlockPos belowPos = playerPos.down();
                net.minecraft.block.BlockState blockState = _mod.getWorld().getBlockState(belowPos);
                String blockName = blockState.getBlock().getName().getString().toLowerCase();
                if (_mod.getPlayer().isOnGround() && blockName.equals("air")) {
                    return "dirt";
                }
                return blockName;
            } catch (Exception e) {
                return "unknown";
            }
        } else {
            return "void";
        }
    }

    public String getGroundBlockForPlayer(PlayerEntity player) {
        if (_mod.getWorld() != null && player != null) {
            try {
                net.minecraft.util.math.BlockPos playerPos = player.getBlockPos();
                net.minecraft.util.math.BlockPos belowPos = playerPos.down();
                net.minecraft.block.BlockState blockState = _mod.getWorld().getBlockState(belowPos);
                return blockState.getBlock().getName().getString().toLowerCase();
            } catch (Exception e) {
                return "unknown";
            }
        }
        return "unknown";
    }

    public String getHeldItem() {
        //#if MC >= 12111
        //$$ if (AltoClef.inGame() && _mod.getPlayer() != null) {
        //$$     java.util.List<ItemStack> handItems = java.util.List.of(_mod.getPlayer().getMainHandStack(), _mod.getPlayer().getOffHandStack());
        //$$     for (ItemStack item : handItems) {
        //#else
        if (AltoClef.inGame() && _mod.getPlayer() != null && _mod.getPlayer().getHandItems() != null) {
            for (ItemStack item : _mod.getPlayer().getHandItems()) {
        //#endif
                if (item.getItem() != null) {
                    String itemName = item.getItem().getName().getString().toLowerCase();
                    if (!itemName.equals("air")) {
                        if (item.contains(DataComponentTypes.CUSTOM_NAME)) {
                            String itemCustomName = item.getName().getString().toLowerCase();
                            return itemName + " (named " + itemCustomName + ")";
                        }
                        return itemName;
                    }
                }
            }
            return "nothing";
        } else {
            return "nothing";
        }
    }

    public PlayerEntity getEntity(String playerName) {
        if (AltoClef.inGame() && _mod.getPlayer() != null) {
            Optional<PlayerEntity> player = _mod.getEntityTracker().getPlayerEntity(playerName);
            return player.orElse(null);
        } else {
            return null;
        }
    }

    public String getInfo() {
        String result = "";
        for (String value : CentralGameInfoDict.values()) {
            if (!value.isBlank()) {
                result += value + " ";
            }
        }
        if (callbackstarted)
            result += "CB=ON";
        return result.strip();
    }

    public String getInfo(String key) {
        return getInfo(key, "");
    }

    public String getInfo(String key, String defolt) {
        return CentralGameInfoDict.getOrDefault(key, defolt);
    }

    public void InitPythonCallback() {
        _cb = (PythonCallback) _mod.getGateway().getPythonServerEntryPoint(new Class[]{PythonCallback.class});
    }

    boolean callbackstarted = false;

    public boolean getCallbackServerStatusFast() {
        return callbackstarted;
    }

    public boolean IsCallbackServerStarted() {
        boolean result = false;
        try {
            _cb.isStarted();
            result = true;
        } catch (Py4JException e) {
            // don't print, it's normal if there's errors, it just can't connect
        } catch (Exception e) {
            // unknown error but we won't allow pipeline to crash
        }
        callbackstarted = result;
        return result;
    }

    public PythonCallback get_cb() {
        return _cb;
    }

    AgentState _state = new AgentState();

    public boolean handshake() {
        return true;
    }

    public String saayHellooo(String name) {
        return "Hello, " + name + "!" + Items.SOUL_SAND.getName().getString();
    }

    public AgentState getState() {
        return _state;
    }

    public void setEmotionalState(String state) {
        _state.emotionalState = state;
    }

    public void setFocusPlayerName(String name) {
        _state.focusPlayerName = name;
    }

    /*
     * DO NOT USE IT FROM PYTHON! NOT WORKED!!!
     * We approve implicit state field definition like this from Python part:
     * ```python
     * state = mc.getState()
     * state.emotionalState = "angry"
     * mc.setState(state)
     * ```
     */
    public void setState(AgentState state) {
        _state = state;
    }

    public boolean inGame() {
        return Boolean.TRUE.equals(executeInNetworkThread(AltoClef::inGame));
    }

    public void onStrongChatMessage(WhisperChecker.MessageResult message) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                Map<String, String> messageDict = new HashMap<>();
                messageDict.put("user", message.from);
                messageDict.put("msg", message.message);
                messageDict.put("parse_type", "parsed");
                messageDict.put("message_type", "chat");
                // altoclef's WhisperChecker.MessageResult only has from and message fields
                // Extended fields (clan, team, rank, etc.) are autoclef-specific - not available here
                _cb.onVerifedChat(messageDict);
            }
        });
    }

    public void onWeakChatMessage(String message) {
        try {
            executeInNetworkThread(() -> {
                if (IsCallbackServerStarted()) {
                    Map<String, String> messageDict = new HashMap<>();
                    messageDict.put("parse_type", "unparsed");
                    messageDict.put("message_type", "chat");
                    messageDict.put("msg", message);
                    _cb.onVerifedChat(messageDict);
                }
            });
        } catch (Exception e) {
            Debug.logInternal("onWeakChatMessage error: " + e.getMessage());
        }
    }

    public void onCustomMessage(Map<String, String> messageDict) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onVerifedChat(messageDict);
            }
        });
    }

    public void ChatMessage(String msg) {
        executeInNetworkThread(() -> {
            if (msg != null) {
                if (AltoClef.inGame() && !msg.isBlank()) {
                    _mod.getMessageSender().enqueueChat(msg, MessagePriority.ASAP);
                }
            }
        });
    }

    public void RunInnerCommand(String command) {
        MinecraftClient.getInstance().execute(() -> {
            AltoClef.getCommandExecutor().execute(command);
        });
    }

    public void CaptchaSolvedSend(String msg, double accuracy) {
        if (AltoClef.inGame()) {
            Debug.logMessage("GOT CAPTCHA SOLVING! >" + msg + "< acc=" + accuracy);
            _mod.getMessageSender().enqueueChat(msg, MessagePriority.ASAP);
        }
    }

    public boolean attackPlayer(String playerName) {
        if (AltoClef.inGame()) {
            return _mod.getDamageTracker().getThreatTable().pursue(playerName);
        }
        return false;
    }

    public boolean avoidPlayer(String playerName) {
        if (AltoClef.inGame()) {
            return _mod.getDamageTracker().getThreatTable().avoid(playerName);
        }
        return false;
    }

    public boolean isAttacking(String playerName) {
        if (AltoClef.inGame()) {
            return _mod.getDamageTracker().getThreatTable().shouldAttack(playerName);
        }
        return false;
    }

    public boolean isAvoiding(String playerName) {
        if (AltoClef.inGame()) {
            return _mod.getDamageTracker().getThreatTable().shouldAvoid(playerName);
        }
        return false;
    }

    /** Queue task commands with the game tick; task lifecycle and behaviour scopes are not thread-safe. */
    public void ExecuteCommand(String cmd) {
        RunInnerCommand(cmd);
    }

    public void ConnectToServer(String ip) {
        MinecraftClient.getInstance().execute(() -> {
            _mod.getTaskRunner().gameMenuTaskChain.connectToServer(ip);
        });
    }

    /**
     * Deliberately leave the current server and cancel pending menu reconnects.
     * Use before stopping survival tasks or copying an offline checkpoint.
     * Does not stop tasks or change autoReconnect settings; a later explicit
     * ConnectToServer can connect normally. Returns true only after the client
     * thread has completed the disconnect and the world is absent. False means
     * failure, timeout or an in-flight ConnectScreen connection: keep survival
     * defence active and inspect client state.
     */
    public boolean disconnectFromServer() {
        return Boolean.TRUE.equals(onClientThread(() -> {
            _mod.getTaskRunner().gameMenuTaskChain.disconnectFromServer(MinecraftClient.getInstance());
            return !AltoClef.inGame();
        }, false));
    }

    public Map<String, String> CentralGameInfoDict = new HashMap<>();

    public Map<String, String> getServerInfoDict() {
        return CentralGameInfoDict;
    }

    public void UpdateServerInfo(String field, String value) {
        executeInNetworkThread(() -> {
            if (!field.isBlank() && !value.isBlank()) {
                if (CentralGameInfoDict.containsKey(field)) {
                    if (!CentralGameInfoDict.get(field).equals(value)) {
                        putInfo(field, value);
                    }
                } else {
                    putInfo(field, value);
                }
            }
        });
    }

    void putInfo(String field, String value) {
        executeInNetworkThread(() -> {
            CentralGameInfoDict.put(field, value);
            if (IsCallbackServerStarted()) {
                _cb.onUpdateServerInfo(CentralGameInfoDict);
            }
        });
    }

    /**
     * Put a line in the chat ring and NOTHING ELSE.
     *
     * <p>Recording used to be welded to {@link #onChatMessage}, which is reached only through
     * {@code Butler.onReceiveChat} — and AltoClef drops every line carrying the mod's own chat
     * prefix before it gets there, because Butler must not parse the bot's own log as server
     * chat. The consequence was that the mod's OWN errors were the one class of message the ring
     * could never hold, while every scenario carried a green "no command errors in chat".
     * So the two jobs are separated: the ring records what the client saw, Butler still sees only
     * what it should.
     */
    public void recordChat(String msg) {
        if (msg == null) {
            return;
        }
        _chatLog.addLast(msg);
        while (_chatLog.size() > CHAT_LOG_MAX) _chatLog.pollFirst();
    }

    /** Drop the ring, so a scenario's chat is that scenario's and not the container's lifetime. */
    public void clearRecentChat() {
        _chatLog.clear();
    }

    public void onChatMessage(String msg) {
        // The ring already has the line: recordChat runs first for every incoming message, and
        // adding it here as well put each line in twice.
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onChatMessage(msg);
            }
        });
    }

    /** Last `n` chat lines this client saw (oldest first, newest last). PULL access over py4j so
     *  external control reads chat without the log file; returns a plain List for py4j auto-convert. */
    public java.util.List<String> getRecentChat(int n) {
        java.util.ArrayList<String> all = new java.util.ArrayList<>(_chatLog);
        int from = Math.max(0, all.size() - Math.max(0, n));
        return new java.util.ArrayList<>(all.subList(from, all.size()));
    }

    public void onDeath(String killer) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onDeath(killer);
            }
        });
    }

    public void onKill(String killed) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onKill(killed);
            }
        });
    }

    public String executeAgentCommand(String cmd) {
        try {
            if (IsCallbackServerStarted() && cmd != null && !cmd.isBlank()) {
                return _cb.agentCommandRequest(cmd);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return "Not connected or error when execution queued.";
    }

    public void onAutoclefEvent(String type, String description) {
        try {
            if (IsCallbackServerStarted() && description != null && !description.isBlank() && type != null && !type.isBlank()) {
                _cb.onAutoclefEvent(type, description);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void onAutoclefEvent(String description) {
        try {
            if (IsCallbackServerStarted() && description != null && !description.isBlank()) {
                _cb.onAutoclefEvent("mc_executor_event", description);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void onCaptchaSolveRequest(byte[] image_bytes) {
        try {
            if (IsCallbackServerStarted()) {
                Debug.logMessage("SENDING TO CALLBACK!");
                _cb.onCaptchaSolveRequest(image_bytes);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void onDamage(float amount) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onDamage(amount);
            }
        });
    }

    public void onDamageConfirmed(String damaged, String attacker, float amount) {
        executeInNetworkThread(() -> {
            if (IsCallbackServerStarted()) {
                _cb.onDamageConfirmed(damaged, attacker, amount);
            }
        });
    }

    public Vec3d Nuller() {
        return null;
    }

    public Rotation getGoalRotation() {
        Rotation result = null;
        if (AltoClef.inGame()) {
            Vec3d goal = currentGoalVec();
            if (goal != null) {
                Rotation targetrot = LookHelper.getLookRotation(_mod, goal);
                result = LookHelper.getLookRotation().subtract(targetrot);
            }
        }
        return result;
    }

    /**
     * Is the bot navigating somewhere right now?
     *
     * <p>An agent-facing primitive has to be honest, and this one answered NO always. It read the
     * legacy engine's path; tungsten drives, so that Optional is permanently empty and every agent
     * asking "are you going anywhere" was told no while the bot walked past it. The name is kept
     * because agents call it; the answer now comes from whichever engine is actually driving.
     */
    public boolean hasBaritoneGoal() {
        if (!AltoClef.inGame()) {
            return false;
        }
        if (adris.altoclef.util.helpers.TungstenHelper.isActive()
                || kaptainwutax.tungsten.path.movements.MovementQueue.isRunning()
                || kaptainwutax.tungsten.task.BlockPathWalker.isRunning()) {
            return true;
        }
        // LEGACY FALLBACK DELETED (G-1.58: "sample pdLegacy, then delete the fallback").
        // pdLegacy read 0 on every run of every course measured -- the legacy engine never drives,
        // so asking it whether a path exists could only ever answer no.
        return Nav.hasGoal();
    }

    /**
     * Where the bot is navigating to right now, and which part of tungsten is taking it there.
     *
     * <p>Call it to learn the bot's current movement target: after issuing a goto/follow/task, to
     * check it is heading where you meant, or before deciding whether to interrupt it. Cheap and
     * read-only; it never starts or stops anything.
     *
     * <p>Returns a map, always (never null):
     * <ul>
     *   <li>{@code active} (bool) — false when nothing is navigating; then only {@code active}
     *       (and possibly {@code error}) is present.</li>
     *   <li>{@code source} (str) — which engine owns the target, in priority order:
     *       {@code "follow"} (chasing an entity), {@code "task"} (the altoclef movement drive's goal,
     *       i.e. the target of the running task), {@code "fastNavigator"} (the block planner's goal),
     *       {@code "pathfinder"} (the physics A* target), {@code "walker"} (end of the block route
     *       being walked), {@code "movementQueue"} (end of the queued movements),
     *       {@code "followPlayer"} (following a named player whose entity is not loaded).</li>
     *   <li>{@code x, y, z} (float) and {@code distance} (float, from the player's feet) — present
     *       when the target has a position; absent for e.g. a followed player out of range.</li>
     *   <li>{@code entity} (map: {@code id}, {@code name}, {@code type}) — only for
     *       {@code "follow"}, only when the entity is still alive and in the world.</li>
     *   <li>{@code targetName} (str) — the player name for {@code "followPlayer"}.</li>
     *   <li>{@code engines} (map of bool) — every engine that is running, so a target reported by
     *       one engine can be seen alongside the others that are moving the body.</li>
     *   <li>{@code error} (str) — only if reading the state failed; {@code active} is then false.</li>
     * </ul>
     *
     * <p>Replaces the old baritone goal read: baritone is no longer compiled, tungsten is the only
     * pathfinder. The previous version returned a raw Vec3d, or null when idle.
     */
    public Map<String, Object> getCurrentGoal() {
        Map<String, Object> idle = new LinkedHashMap<>();
        idle.put("active", false);
        if (!AltoClef.inGame()) return idle;
        // Already on the client thread (an in-process caller): read directly, never queue onto
        // ourselves and wait.
        MinecraftClient mcNow = MinecraftClient.getInstance();
        Map<String, Object> out = mcNow != null && mcNow.isOnThread()
                ? describeNavTarget()
                : onClientThread(this::describeNavTarget, null);
        if (out == null) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("active", false);
            err.put("error", "client thread did not answer");
            return err;
        }
        return out;
    }

    /** Fresh window for the altoclef drive's published goal: it is re-stamped every drive tick,
     *  and never cleared when a task simply ends, so an old stamp means nobody is driving. */
    private static final long DRIVE_GOAL_FRESH_MS = 1500;

    /** Body of {@link #getCurrentGoal()}; runs on the client thread. Never throws. */
    private Map<String, Object> describeNavTarget() {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            net.minecraft.client.network.ClientPlayerEntity player = mc == null ? null : mc.player;
            net.minecraft.client.world.ClientWorld world = mc == null ? null : mc.world;
            if (player == null || world == null) {
                out.put("active", false);
                return out;
            }

            boolean followOn = kaptainwutax.tungsten.task.FollowEntityTask.isActive();
            boolean followPlayerOn = kaptainwutax.tungsten.task.FollowPlayerTask.isActive();
            Vec3d fnGoal = kaptainwutax.tungsten.task.FastNavigator.currentGoal();
            boolean pathfinderOn = isTungstenActive();
            List<net.minecraft.util.math.BlockPos> route = kaptainwutax.tungsten.task.BlockPathWalker.routeForOverlay();
            boolean walkerOn = kaptainwutax.tungsten.task.BlockPathWalker.isRunning();
            boolean queueOn = kaptainwutax.tungsten.path.movements.MovementQueue.isRunning();
            Vec3d driveGoal = adris.altoclef.tasks.movement.CustomBaritoneGoalTask.lastGoalVec;
            long driveAt = adris.altoclef.tasks.movement.CustomBaritoneGoalTask.lastGoalAtMs;
            boolean driveFresh = driveGoal != null
                    && System.currentTimeMillis() - driveAt <= DRIVE_GOAL_FRESH_MS;

            Map<String, Object> engines = new LinkedHashMap<>();
            engines.put("follow", followOn);
            engines.put("followPlayer", followPlayerOn);
            engines.put("task", driveFresh);
            engines.put("fastNavigator", fnGoal != null);
            engines.put("pathfinder", pathfinderOn);
            engines.put("walker", walkerOn);
            engines.put("movementQueue", queueOn);

            String source = null;
            Vec3d target = null;

            // 1. Entity chase: the entity itself is the target, but only while it is really there.
            if (followOn) {
                net.minecraft.entity.Entity ent = kaptainwutax.tungsten.task.FollowEntityTask.getTarget();
                if (ent != null && !ent.isRemoved() && ent.isAlive()
                        && world.getEntityById(ent.getId()) == ent) {
                    source = "follow";
                    target = new Vec3d(ent.getX(), ent.getY(), ent.getZ());
                    Map<String, Object> e = new LinkedHashMap<>();
                    e.put("id", ent.getId());
                    e.put("name", ent.getName() == null ? "" : ent.getName().getString());
                    e.put("type", net.minecraft.registry.Registries.ENTITY_TYPE.getId(ent.getType()).toString());
                    out.put("entity", e);
                }
                // Entity gone: the chase heads for the last sighting through the engines below.
            }
            // 2. The running task's movement goal (what the bot is trying to reach).
            if (source == null && driveFresh && finite(driveGoal)) {
                source = "task";
                target = driveGoal;
            }
            // 3. Block planner goal.
            if (source == null && finite(fnGoal)) {
                source = "fastNavigator";
                target = fnGoal;
            }
            // 4. Physics A* target (a stale value is left in the field when idle, so gate on active).
            if (source == null && pathfinderOn) {
                Vec3d t = kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.TARGET;
                if (finite(t)) {
                    source = "pathfinder";
                    target = t;
                }
            }
            // 5. End of the block route being walked.
            if (source == null && walkerOn && route != null && !route.isEmpty()) {
                net.minecraft.util.math.BlockPos end = route.get(route.size() - 1);
                if (end != null) {
                    source = "walker";
                    target = new Vec3d(end.getX() + 0.5, end.getY(), end.getZ() + 0.5);
                }
            }
            // 6. End of the queued movements.
            if (source == null && queueOn) {
                List<kaptainwutax.tungsten.path.movements.Movement> rem =
                        kaptainwutax.tungsten.path.movements.MovementQueue.remainingForOverlay();
                if (rem != null && !rem.isEmpty()) {
                    kaptainwutax.tungsten.path.movements.Movement last = rem.get(rem.size() - 1);
                    net.minecraft.util.math.BlockPos end = last == null ? null : last.getDest();
                    if (end != null) {
                        source = "movementQueue";
                        target = new Vec3d(end.getX() + 0.5, end.getY(), end.getZ() + 0.5);
                    }
                }
            }
            // 7. Following a named player whose entity is not loaded: no position, but a target.
            if (source == null && followPlayerOn) {
                source = "followPlayer";
                String n = kaptainwutax.tungsten.task.FollowPlayerTask.getTargetName();
                out.put("targetName", n == null ? "" : n);
            }
            if (source != null && followPlayerOn && !out.containsKey("targetName")) {
                String n = kaptainwutax.tungsten.task.FollowPlayerTask.getTargetName();
                if (n != null) out.put("targetName", n);
            }

            if (source == null) {
                Map<String, Object> idle = new LinkedHashMap<>();
                idle.put("active", false);
                idle.put("engines", engines);
                return idle;
            }
            out.put("active", true);
            out.put("source", source);
            if (target != null) {
                out.put("x", target.x);
                out.put("y", target.y);
                out.put("z", target.z);
                double dx = target.x - player.getX(), dy = target.y - player.getY(), dz = target.z - player.getZ();
                out.put("distance", Math.sqrt(dx * dx + dy * dy + dz * dz));
            }
            out.put("engines", engines);
            return out;
        } catch (Throwable t) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("active", false);
            err.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
            return err;
        }
    }

    private static boolean finite(Vec3d v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    /** The current target as a vector for in-process callers, null when idle. */
    private Vec3d currentGoalVec() {
        Map<String, Object> g = getCurrentGoal();
        if (!Boolean.TRUE.equals(g.get("active"))) return null;
        Object x = g.get("x"), y = g.get("y"), z = g.get("z");
        if (!(x instanceof Double) || !(y instanceof Double) || !(z instanceof Double)) return null;
        return new Vec3d((Double) x, (Double) y, (Double) z);
    }

    /** The current navigation target as "x y z" (one decimal), or "" when there is none.
     *  Same source as {@link #getCurrentGoal()}. */
    public String getCurrentGoalString() {
        Vec3d goal = currentGoalVec();
        if (goal == null) return "";
        return String.format("%.1f %.1f %.1f", goal.x, goal.y, goal.z);
    }

    public void callPythonMethod() {
        // stub
    }

    public String getLastTalkingPlayer() {
        return last_talking_player;
    }

    public double getHealth() {
        return _mod.getPlayer() == null ? 0 : (double) _mod.getPlayer().getHealth();
    }

    public double getSpeed() {
        return _mod.getPlayer() == null ? 0 : (double) _mod.getPlayer().getMovementSpeed();
    }

    public Vec3d getSpeedVector() {
        return _mod.getPlayer() == null ? new Vec3d(0, 0, 0) : _mod.getPlayer().getVelocity();
    }

    public double getPitch() {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getPitch();
    }

    public double getPitch(double TickDelta) {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getPitch((float) TickDelta);
    }

    public double getYaw() {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getYaw();
    }

    public double getYaw(double TickDelta) {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getYaw((float) TickDelta);
    }

    public Vec3d getAngVector() {
        return _mod.getPlayer() == null ? new Vec3d(0, 0, 0) : _mod.getPlayer().getRotationVector();
    }

    /** Last n per-tick yaw samples (oldest first) — for quantifying aim jitter (the shake):
     *  a test computes the Δyaw sign-reversal rate (few = smooth, many/s = shaky). */
    public java.util.List<Double> getAimSamples(int n) {
        float[] a = kaptainwutax.tungsten.util.AimSampler.last(n);
        java.util.List<Double> out = new java.util.ArrayList<>(a.length);
        for (float y : a) out.add((double) y);
        return out;
    }

    public double getSpeedX() {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getVelocity().getX();
    }

    public double getSpeedY() {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getVelocity().getY();
    }

    public double getSpeedZ() {
        return _mod.getPlayer() == null ? 0 : _mod.getPlayer().getVelocity().getZ();
    }

    public double getSpeedXZ() {
        return _mod.getPlayer() == null ? 0 : Math.sqrt(Math.pow(_mod.getPlayer().getVelocity().getX(), 2) + Math.pow(_mod.getPlayer().getVelocity().getZ(), 2));
    }

    /** Full ordered descriptions of the current task chain, copied on the client thread.
     *  Empty if there is no current chain; a timeout returns an explicit error description. */
    public List<String> getTaskChain() {
        // TaskChain.tick clears/repopulates its ArrayList on the client thread. Reading its
        // stream from py4j raced that clear and dereferenced a null element during a portal
        // replay (G108 checkpoint diagnostic, 2026-10-01). Copy full task descriptions
        // on the owning thread.
        return onClientThread(() -> {
            var chain = _mod.getTaskRunner().getCurrentTaskChain();
            if (chain == null) return List.<String>of();
            return chain.getTasks().stream().map(Task::toString).toList();
        }, List.of("error: client thread timeout"));
    }

    /** Cumulative task child-selection vetoes, including those below a wrapper. Compare deltas
     *  around a task to verify interruption guards ran; these are not death or success counts.
     *  Explicit user stop and priority-chain preemption bypass child-selection guards. */
    public Map<String, Object> getTaskInterruptionStats() {
        return onClientThread(() -> Map.<String, Object>of(
                "vetoes", Task.interruptionVetoes,
                "descendantVetoes", Task.descendantInterruptionVetoes,
                "lastVeto", Task.lastInterruptionVeto),
                Map.of("error", "client thread timeout"));
    }

    /** Start/stop a bounded diagnostic trace of task decisions and end-of-client-tick
     *  body, keys and route ownership. Off by default; enabling clears previous rows.
     *  Disabling retains them. Does not change movement or interruption decisions. */
    public boolean setMovementTrace(boolean enabled) {
        return onClientThread(() -> {
            adris.altoclef.tasksystem.TaskMovementTrace.setEnabled(enabled);
            return true;
        }, false);
    }

    /** JSON rows after the given sequence, from the last 2048 movement observations.
     *  Pass zero for a new trace, then the last row's seq. Read on the client thread;
     *  a sequence gap means rows were evicted. Error rows and a timeout
     *  are explicit, so an incomplete recording cannot count as a verified handoff. */
    public List<String> getMovementTrace(long afterSequence) {
        return onClientThread(() -> adris.altoclef.tasksystem.TaskMovementTrace.snapshot(afterSequence),
                List.of("{\"error\":\"client thread timeout\"}"));
    }

    public String getThreatStatus() {
        String threatStatus = _mod.getDamageTracker().getThreatStatus();
        if (threatStatus != null) {
            return threatStatus;
        }
        return "";
    }

    public int compareThreatsByDistance(PlayerThreat a, PlayerThreat b, PlayerThreat c) {
        if (a != null && a.lastPos != null && a.lastRotationVec != null && b != null && b.lastPos != null && b.lastRotationVec != null && c != null && c.lastPos != null) {
            double probA = c.lastPos.distanceTo(a.lastPos);
            double probB = c.lastPos.distanceTo(b.lastPos);
            return -Double.compare(probB, probA);
        }
        return 0;
    }

    public ArrayList<PlayerThreat> nearsetPlayerThreats(List<AbstractClientPlayerEntity> playerList, int limit) {
        PlayerEntity self = _mod.getPlayer();
        ArrayList<PlayerThreat> nearsetPlayerThreats = new ArrayList<>();
        if (playerList != null && self != null && self.getName() != null && _mod.getWorld() != null) {
            Vec3d selfPos = self.getPos();
            if (selfPos != null) {
                for (AbstractClientPlayerEntity player : playerList) {
                    if (player != null && player.getName() != null) {
                        PlayerThreat playerThreat = _mod.getDamageTracker().getThreatTable().getPlayerThreat(player.getName().getString());
                        if (limit <= 0) {
                            break;
                        }
                        // ⛔ FIXED 2026-09-05: `limit--` used to run on every iterated player,
                        // whether or not playerThreat was null -- so a caller asking for the
                        // nearest 5 threats could get fewer than 5 back (or even zero) whenever
                        // early entries in the (not-yet-distance-sorted) playerList had no threat
                        // record yet, even though later entries did. The limit should only be
                        // spent on entries actually added to the result.
                        if (playerThreat != null) {
                            nearsetPlayerThreats.add(playerThreat);
                            limit--;
                        }
                    }
                }
                PlayerThreat selfThreat = _mod.getDamageTracker().getThreatTable().getPlayerThreat(self.getName().getString());
                if (selfThreat != null) {
                    nearsetPlayerThreats.sort((a, b) -> {
                        return compareThreatsByDistance(a, b, selfThreat);
                    });
                }
            }
        }
        return nearsetPlayerThreats;
    }

    public ArrayList<PlayerThreat> nearsetPlayerThreats(int limit) {
        return nearsetPlayerThreats(_mod.getDamageTracker().getPlayerList(), limit);
    }

    public List<String> nearestPlayersInfo(int limit) {
        List<String> playersStrings = new ArrayList<>();
        ArrayList<PlayerThreat> nearsetPlayerThreats = nearsetPlayerThreats(limit);
        int count = 0;
        for (PlayerThreat threat : nearsetPlayerThreats) {
            if (limit > 0) {
                count += 1;
                // playerThreatInfo is autoclef-specific; use toString() as fallback
                playersStrings.add(threat.toString());
                limit--;
            } else {
                break;
            }
        }
        return playersStrings;
    }

    public String nearestPlayersInfo(int limit, boolean _string) {
        List<String> nearestPlys = nearestPlayersInfo(limit);
        if (!nearestPlys.isEmpty()) {
            return "Nearest players info:\n\n"
                    + String.join("\n", nearestPlayersInfo(limit))
                    + "\n\n---";
        } else {
            return "";
        }
    }

    boolean attackable(AbstractClientPlayerEntity player) {
        return player != null && !player.isInCreativeMode() && !player.isSpectator() && !player.isInvulnerable();
    }

    GameMode getGameMode(AbstractClientPlayerEntity player) {
        if (player == null)
            return GameMode.SURVIVAL;
        if (player.isInCreativeMode())
            return GameMode.CREATIVE;
        if (player.isSpectator())
            return GameMode.SPECTATOR;
        return GameMode.SURVIVAL;
    }

    public List<Map<String, String>> getPlayersInfo(int limit) {
        PlayerEntity self = _mod.getPlayer();
        List<Map<String, String>> list = new ArrayList<>();
        if (self != null) {
            Vec3d selfPos = self.getPos();
            if (selfPos != null) {

                List<AbstractClientPlayerEntity> playerList = _mod.getDamageTracker().getPlayerList();
                Map<String, AbstractClientPlayerEntity> playerListMap = new HashMap<>();

                for (AbstractClientPlayerEntity player : playerList) {
                    if (player != null && player.getName() != null) {
                        playerListMap.put(player.getName().getString(), player);
                    }
                }

                ArrayList<PlayerThreat> nearsetPlayerThreats = nearsetPlayerThreats(playerList, limit);

                for (PlayerThreat threat : nearsetPlayerThreats) {
                    AbstractClientPlayerEntity player = playerListMap.get(threat.name);
                    if (player == null) continue;
                    Text nameText = player.getName();
                    Vec3d pos = threat.lastPos;
                    if (nameText != null && pos != null) {
                        Map<String, String> playerInfoMap = new HashMap<>();
                        playerInfoMap.put("name", threat.name);
                        playerInfoMap.put("health", String.valueOf(threat.lastHealth));
                        playerInfoMap.put("distance", String.valueOf(pos.distanceTo(self.getPos())));
                        playerInfoMap.put("is_looking_at_you_prob", String.valueOf(getLookingProbability(player, self)));
                        Item item = player.getMainHandStack().getItem();
                        if (item != null) {
                            playerInfoMap.put("hand_item", item.toString());
                        } else {
                            playerInfoMap.put("hand_item", "");
                        }
                        playerInfoMap.put("ground_block", getGroundBlockForPlayer(player));
                        playerInfoMap.put("weapon_threat", threat.weaponThreat.toString());
                        playerInfoMap.put("avoiding", String.valueOf(!threat.shouldAvoidTimer.elapsed()));
                        playerInfoMap.put("attacking", String.valueOf(!threat.shouldKillTimer.elapsed()));
                        playerInfoMap.put("in_combat", String.valueOf(!threat.combatEngagementTimer.elapsed()));
                        playerInfoMap.put("recently_damaged", String.valueOf(!threat.damagedTimer.elapsed()));
                        playerInfoMap.put("recently_attacked", String.valueOf(!threat.lastAttackTimer.elapsed()));
                        playerInfoMap.put("attackable", String.valueOf(attackable(player)));
                        playerInfoMap.put("gamemode", getGameMode(player).asString());
                        playerInfoMap.put("godmode", String.valueOf(player.isInvulnerable()));
                        playerInfoMap.put("is_operator", String.valueOf(player.isCreativeLevelTwoOp()));
                        playerInfoMap.put("position", String.format("%.0f, %.0f, %.0f", pos.x, pos.y, pos.z));
                        list.add(playerInfoMap);
                    }
                }
            }
        }
        return list;
    }

    /**
     * NON-PLAYER entities around the bot (mobs + dropped items, everything loaded), nearest first.
     * Players are in getPlayersInfo. Pure data exposure over EntityTracker.getAllTrackedEntities()
     * (it read getCloseEntities() until 2026-09-28, which is only what a sword can reach, so the
     * agent saw no mob or drop further than about 3.5 blocks) —
     * closes the TARGET.md Level-0/1 gap "know WHERE mobs/drops are nearby" (agent decides what to do).
     * py4j auto-converts List<Map> to a Python list of dicts. limit<=0 = no cap.
     */
    public List<Map<String, String>> getEntitiesInfo(int limit) {
        return onClientThread(() -> describeLoadedEntities(limit), List.of());
    }

    private List<Map<String, String>> describeLoadedEntities(int limit) {
        List<Map<String, String>> list = new ArrayList<>();
        PlayerEntity self = _mod.getPlayer();
        if (self == null) return list;
        Vec3d selfPos = self.getPos();
        if (selfPos == null) return list;
        List<net.minecraft.entity.Entity> close;
        try {
            close = _mod.getEntityTracker().getAllTrackedEntities();
        } catch (Exception e) {
            return list;
        }
        List<net.minecraft.entity.Entity> ents = new ArrayList<>();
        for (net.minecraft.entity.Entity e : close) {
            if (e == null || e == self || e instanceof PlayerEntity) continue;
            ents.add(e);
        }
        ents.sort((a, b) -> Double.compare(a.squaredDistanceTo(selfPos), b.squaredDistanceTo(selfPos)));
        int n = 0;
        for (net.minecraft.entity.Entity e : ents) {
            if (limit > 0 && n >= limit) break;
            Vec3d pos = e.getPos();
            if (pos == null) continue;
            Map<String, String> m = new HashMap<>();
            m.put("id", String.valueOf(e.getId()));
            try {
                m.put("type", net.minecraft.registry.Registries.ENTITY_TYPE.getId(e.getType()).getPath());
            } catch (Exception ex) {
                m.put("type", "unknown");
            }
            m.put("distance", String.format("%.1f", pos.distanceTo(selfPos)));
            m.put("position", String.format("%.0f, %.0f, %.0f", pos.x, pos.y, pos.z));
            // Exact source position (kept beside the old rounded "position", which rounds -115.6
            // to -116 and put a planner in the neighbouring cell). blockX/Y/Z is the cell the
            // entity is in: floor, which is right for negative fractions too (-115.6 -> -116).
            m.put("x", String.format(java.util.Locale.ROOT, "%.3f", pos.x));
            m.put("y", String.format(java.util.Locale.ROOT, "%.3f", pos.y));
            m.put("z", String.format(java.util.Locale.ROOT, "%.3f", pos.z));
            m.put("blockX", String.valueOf(net.minecraft.util.math.MathHelper.floor(pos.x)));
            m.put("blockY", String.valueOf(net.minecraft.util.math.MathHelper.floor(pos.y)));
            m.put("blockZ", String.valueOf(net.minecraft.util.math.MathHelper.floor(pos.z)));
            boolean isItem = e instanceof net.minecraft.entity.ItemEntity;
            m.put("is_item", String.valueOf(isItem));
            if (isItem) {
                ItemStack st = ((net.minecraft.entity.ItemEntity) e).getStack();
                m.put("item", st.getItem().toString());
                m.put("count", String.valueOf(st.getCount()));
            }
            boolean living = e instanceof net.minecraft.entity.LivingEntity;
            m.put("is_hostile", String.valueOf(e instanceof net.minecraft.entity.mob.HostileEntity));
            m.put("is_mob", String.valueOf(living && !isItem));
            if (living) m.put("health", String.format("%.0f", ((net.minecraft.entity.LivingEntity) e).getHealth()));
            if (e.getName() != null) m.put("name", e.getName().getString());
            list.add(m);
            n++;
        }
        return list;
    }

    /**
     * Block at an exact coordinate (TARGET.md Level 1 "check the block type at a coordinate").
     * Mirrors getGroundBlock's world access. name+id+hardness+air+replaceable.
     */
    /** Shield-block primitive: raise the shield (must be in a hand) for N ticks. */
    public boolean shieldBlock(int ticks) {
        try {
            net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                    kaptainwutax.tungsten.task.ShieldBlocker.hold(ticks));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Bow-shot primitive: aim with the trajectory solver (moving-target lead),
     *  charge and release at the named player. Needs a bow in hand and arrows.
     *  Returns false if the player is not visible in the world. */
    public boolean shootArrowAt(String playerName) {
        try {
            if (_mod.getWorld() == null) return false;
            for (net.minecraft.entity.player.PlayerEntity p : _mod.getWorld().getPlayers()) {
                if (p.getName().getString().equalsIgnoreCase(playerName)) {
                    net.minecraft.entity.player.PlayerEntity target = p;
                    net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                            kaptainwutax.tungsten.task.BowShooter.shootAt(target));
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Trajectory prediction only (no shot): yaw/pitch/flightTicks for hitting
     *  the named player with a full-draw arrow, or empty map if unsolvable. */
    public Map<String, String> solveArrowAim(String playerName) {
        Map<String, String> m = new HashMap<>();
        try {
            if (_mod.getWorld() == null || _mod.getPlayer() == null) return m;
            for (net.minecraft.entity.player.PlayerEntity p : _mod.getWorld().getPlayers()) {
                if (p.getName().getString().equalsIgnoreCase(playerName)) {
                    kaptainwutax.tungsten.combat.TrajectorySolver.Solution sol =
                            kaptainwutax.tungsten.combat.TrajectorySolver.solve(
                                    _mod.getPlayer(), p, 1.0);
                    if (sol != null) {
                        m.put("yaw", String.format("%.2f", sol.yaw));
                        m.put("pitch", String.format("%.2f", sol.pitch));
                        m.put("flightTicks", String.valueOf(sol.flightTicks));
                    }
                    return m;
                }
            }
        } catch (Exception e) {
            m.put("error", String.valueOf(e));
        }
        return m;
    }

    /** Client-side kinematics of the named player as THIS bot sees them: position,
     *  getVelocity(), and onGround. Diagnostic/agent primitive — note getVelocity()
     *  is ~0 for a normally-walking remote player (only knockback sets it), so lead
     *  logic should difference position across ticks rather than trust it. */
    public Map<String, String> targetKinematics(String playerName) {
        return onClientThread(() -> {
            Map<String, String> m = new HashMap<>();
            if (_mod.getWorld() == null) return m;
            for (net.minecraft.entity.player.PlayerEntity p : _mod.getWorld().getPlayers()) {
                if (p.getName().getString().equalsIgnoreCase(playerName)) {
                    Vec3d pos = p.getPos();
                    Vec3d v = p.getVelocity();
                    m.put("x", String.format("%.4f", pos.x));
                    m.put("y", String.format("%.4f", pos.y));
                    m.put("z", String.format("%.4f", pos.z));
                    m.put("vx", String.format("%.5f", v.x));
                    m.put("vy", String.format("%.5f", v.y));
                    m.put("vz", String.format("%.5f", v.z));
                    m.put("onGround", String.valueOf(p.isOnGround()));
                    return m;
                }
            }
            return m;
        }, new HashMap<>());
    }

    /** Break-policy prediction: may the tungsten pathfinder mine this block?
     *  Consults BreakRules (config deny lists/zones, block entities,
     *  altoclef protection hook). */
    public boolean canBreakBlock(int x, int y, int z) {
        try {
            if (_mod.getWorld() == null) return false;
            net.minecraft.util.math.BlockPos pos = new net.minecraft.util.math.BlockPos(x, y, z);
            return kaptainwutax.tungsten.path.BreakRules.canBreak(
                    _mod.getWorld(), pos, _mod.getWorld().getBlockState(pos));
        } catch (Exception e) {
            return false;
        }
    }

    /** Predict whether the mod is ALLOWED to place a block at a cell — the
     *  protection policy (allowPlace, protected/claim zones, altoclef
     *  place-avoiders via canPlaceHook). Complements canBreakBlock; the agent
     *  checks this before building. canPlace also requires the cell replaceable;
     *  policyAllows is the protection verdict alone (false = protected/claim). */
    public Map<String, Object> canPlaceBlock(int x, int y, int z) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.world == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            net.minecraft.util.math.BlockPos p = new net.minecraft.util.math.BlockPos(x, y, z);
            out.put("ok", true);
            out.put("canPlace", kaptainwutax.tungsten.path.PlaceRules.canPlace(client.world, p));
            out.put("policyAllows", kaptainwutax.tungsten.path.PlaceRules.allowedByPolicy(p));
            out.put("replaceable", client.world.getBlockState(p).isReplaceable());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /**
     * What the body was doing on the tick it last entered lava -- the lava-entry instrument in
     * WorldSurvivalChain. Read this after a "tried to swim in lava" death instead of guessing:
     * hurtTime > 0 = knocked in, onGround 0 + speed = flung, stage PURSUE + combatFwd 1 = walked in
     * while closing on a target, flee 1 = the flee took it in. entries counts rising edges.
     */
    public Map<String, Object> lavaEntryStats() {
        Map<String, Object> out = new HashMap<>();
        out.put("entries", adris.altoclef.chains.WorldSurvivalChain.lavaEntries);
        out.put("entityTypesTicking", adris.altoclef.util.EntityCullingCompat.exempted);
        out.put("fireballsMet", adris.altoclef.tasks.entity.DeflectFireballTask.fireballsMet);
        out.put("fireballHits", adris.altoclef.tasks.entity.DeflectFireballTask.fireballHits);
        out.put("ballsShielded", adris.altoclef.tasks.entity.ShieldFireballTask.ballsShielded);
        out.put("shelterWindows", adris.altoclef.tasks.movement.CombatShelterTask.windows + "/" + adris.altoclef.tasks.movement.CombatShelterTask.windowCame);
        out.put("shelterRoofs", adris.altoclef.tasks.movement.CombatShelterTask.roofed);
        out.put("shelterHatches", adris.altoclef.tasks.movement.CombatShelterTask.hatches);
        out.put("blazeFight", adris.altoclef.tasks.entity.FightBlazesTask.blows + "/" + adris.altoclef.tasks.entity.FightBlazesTask.shieldTicks);
        out.put("blazeLeft", adris.altoclef.chains.MobDefenseChain.mdBlazeLeft);
        out.put("bridgesOffLowFloor", kaptainwutax.tungsten.path.fast.FastPlanner.planBridgeLowFloor);
        out.put("unsafeHopsHeld", kaptainwutax.tungsten.task.BlockPathWalker.walkerUnsafeHop);
        out.put("landingsHeld", kaptainwutax.tungsten.task.BlockPathWalker.walkerLandingHeld);
        out.put("supportRecoveryTicks", kaptainwutax.tungsten.task.BlockPathWalker.walkerRejoinTicks);
        out.put("hurtTime", adris.altoclef.chains.WorldSurvivalChain.lavaEntryHurtTime);
        out.put("onGround", adris.altoclef.chains.WorldSurvivalChain.lavaEntryOnGround);
        out.put("speedCm", adris.altoclef.chains.WorldSurvivalChain.lavaEntrySpeedCm);
        out.put("flee", adris.altoclef.chains.WorldSurvivalChain.lavaEntryFlee);
        out.put("punk", adris.altoclef.chains.WorldSurvivalChain.lavaEntryPunk);
        out.put("stage", adris.altoclef.chains.WorldSurvivalChain.lavaEntryStage);
        out.put("combatFwd", adris.altoclef.chains.WorldSurvivalChain.lavaEntryCombatFwd);
        out.put("pos", adris.altoclef.chains.WorldSurvivalChain.lavaEntryPos);
        // Second pass (see the field docs): the fall VECTOR and WHO owned the legs, because the
        // first pass read a knockback out of a signature whose zero horizontal speed argues against
        // one, and vgCalls=0 / reposition=0 say the combat pipeline was not driving at all.
        out.put("prev1", adris.altoclef.chains.WorldSurvivalChain.lavaEntryPrev1);
        out.put("prev10", adris.altoclef.chains.WorldSurvivalChain.lavaEntryPrev10);
        out.put("driver", adris.altoclef.chains.WorldSurvivalChain.lavaEntryDriver);
        out.put("fallBefore", adris.altoclef.chains.WorldSurvivalChain.lavaEntryFallBefore);
        out.put("task", adris.altoclef.chains.WorldSurvivalChain.lavaEntryTask);
        out.put("takeoff", adris.altoclef.chains.WorldSurvivalChain.lavaEntryTakeoff);
        out.put("deaths", adris.altoclef.chains.WorldSurvivalChain.deaths);
        out.put("deathTakeoff", adris.altoclef.chains.WorldSurvivalChain.deathTakeoff);
        return out;
    }

    /** Mark a protected area (claim / private) the mod must NOT build or mine in
     *  — a cube of radius r around (x,y,z). Mirrors the anti-cheat convention
     *  "can't break here → treat the surrounding area as claimed". The agent
     *  calls this for claims it knows about; the mod then routes/builds around
     *  it. Adds to both tungsten placeDenyZones and breakDenyZones. */
    public Map<String, Object> markProtectedArea(int x, int y, int z, int r) {
        int[] zone = new int[]{x - r, y - r, z - r, x + r, y + r, z + r};
        kaptainwutax.tungsten.TungstenConfig cfg = kaptainwutax.tungsten.TungstenConfig.get();
        cfg.placeDenyZones.add(zone);
        cfg.breakDenyZones.add(zone);
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("zone", (x - r) + "," + (y - r) + "," + (z - r) + " .. " + (x + r) + "," + (y + r) + "," + (z + r));
        out.put("protectedZones", cfg.placeDenyZones.size());
        return out;
    }

    /** Building policy for shared servers: mine only natural terrain, and optionally never
     *  place blocks (no pillars or bridges left behind). */
    public Map<String, Object> setBuildPolicy(boolean breakOnlyNatural, boolean allowPlace) {
        // keep the current no-break POLICY; allowBreak itself may be cleared for a moment by canReach
        return setBuildPolicy(breakOnlyNatural, allowPlace, !kaptainwutax.tungsten.TungstenConfig.get().noBreakPolicy);
    }

    /** As above, plus allowBreak: false = the pathfinder never mines its way through anything
     *  (on a shared server even "natural" grass, sand and leaves are someone's build). */
    public Map<String, Object> setBuildPolicy(boolean breakOnlyNatural, boolean allowPlace, boolean allowBreak) {
        kaptainwutax.tungsten.TungstenConfig cfg = kaptainwutax.tungsten.TungstenConfig.get();
        cfg.breakOnlyNatural = breakOnlyNatural;
        cfg.allowPlace = allowPlace;
        cfg.allowBreak = allowBreak;
        cfg.noBreakPolicy = !allowBreak; // what NoBreakGuard reads; canReach's toggle leaves it alone
        return Map.of("ok", true, "breakOnlyNatural", cfg.breakOnlyNatural, "allowPlace", cfg.allowPlace,
                "allowBreak", cfg.allowBreak);
    }

    /** Clear all runtime protected areas (place + break deny zones). */
    public Map<String, Object> clearProtectedAreas() {
        kaptainwutax.tungsten.TungstenConfig cfg = kaptainwutax.tungsten.TungstenConfig.get();
        cfg.placeDenyZones.clear();
        cfg.breakDenyZones.clear();
        return Map.of("ok", true);
    }

    /** Which of several candidate cells can the body actually get to, without moving? Each
     *  candidate "x,y,z" (the FEET cell to stand in) gets the navigator's own block planner from
     *  where the body stands, as an exact-cell goal, budgetMs each (100-1500, default 600), at
     *  most 8 candidates. withBreaking=false asks for a route that mines nothing.
     *  @return {ok, results:[{cell, found, reached, endDistance, pathSize, breaks}], best}: reached
     *          = the route ends IN that cell (not merely near it); best = the reached candidate with
     *          the shortest route, or null. busy=true (nothing planned) while the physics search
     *          runs. Read-only: no movement, no keys. */
    public Map<String, Object> canReachAny(List<String> candidates, boolean withBreaking, int budgetMs) {
        Map<String, Object> out = new HashMap<>();
        if (_mod.getWorld() == null || _mod.getPlayer() == null) {
            out.put("ok", false); out.put("reason", "not in game"); return out;
        }
        if (kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.active.get()) {
            out.put("ok", false); out.put("busy", true); out.put("reason", "physics search running"); return out;
        }
        long budget = budgetMs <= 0 ? 600 : Math.max(100, Math.min(1500, budgetMs));
        var startState = onClientThread(kaptainwutax.tungsten.path.fast.FastPlanner::captureStartState, null);
        var startCell = onClientThread(() -> kaptainwutax.tungsten.task.FastNavigator.supportedFeet(
                MinecraftClient.getInstance().player), null);
        if (startState == null || startCell == null) {
            out.put("ok", false); out.put("reason", "client thread timeout"); return out;
        }
        List<Map<String, Object>> results = new ArrayList<>();
        Map<String, Object> best = null;
        // withBreaking applies to these planning calls only (TungstenConfig.withBreakAllowed).
        int n = 0;
        for (String c : candidates == null ? List.<String>of() : candidates) {
            if (n++ >= 8) break;
            Map<String, Object> r = new HashMap<>();
            r.put("cell", c);
            String[] p = String.valueOf(c).trim().split("\\s*,\\s*");
            if (p.length != 3) { r.put("error", "expected x,y,z"); results.add(r); continue; }
            net.minecraft.util.math.BlockPos goal;
            try {
                goal = new net.minecraft.util.math.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            } catch (NumberFormatException e) { r.put("error", "expected integers"); results.add(r); continue; }
            final var requested = goal;
            goal = onClientThread(() -> standCell(MinecraftClient.getInstance().world, requested), requested);
            r.put("goal", goal.getX() + "," + goal.getY() + "," + goal.getZ());
            r.put("normalized", !goal.equals(requested));
            final var fGoal = goal;
            var res = kaptainwutax.tungsten.TungstenConfig.withBreakAllowed(withBreaking,
                    () -> kaptainwutax.tungsten.path.fast.FastPlanner.plan(
                            _mod.getWorld(), startCell, fGoal, budget, null, true, startState));
            boolean found = !res.isEmpty();
            r.put("found", found);
            r.put("reached", found && res.complete);
            if (found) {
                var end = res.path.get(res.path.size() - 1).pos;
                int breaks = 0;
                for (var w : res.path) if (w.toBreak != null) breaks += w.toBreak.size();
                r.put("pathSize", res.path.size());
                r.put("breaks", breaks);
                r.put("endDistance", Math.round(Math.sqrt(end.getSquaredDistance(goal)) * 10) / 10.0);
                if (res.complete && (best == null || res.path.size() < (int) best.get("pathSize"))) best = r;
            }
            results.add(r);
        }
        out.put("ok", true);
        out.put("results", results);
        out.put("best", best == null ? null : best.get("cell"));
        return out;
    }

    /** Reachability prediction: can the block-space pathfinder find a route to
     *  (x,y,z) — optionally with wall-breaking allowed? Returns found flag,
     *  rough path size and how many blocks the plan would mine. Runs a real
     *  block-space search (up to ~3s); returns busy=true if the pathfinder is
     *  already searching. */
    public Map<String, String> canReach(int x, int y, int z, boolean withBreaking) {
        Map<String, String> m = new HashMap<>();
        try {
            if (_mod.getWorld() == null || _mod.getPlayer() == null) {
                m.put("error", "no world/player");
                return m;
            }
            if (kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.active.get()) {
                m.put("busy", "true");
                return m;
            }
            // withBreaking applies to THIS planning call only (TungstenConfig.withBreakAllowed); the
            // global allowBreak, which a live route reads, is not touched.
            // ⛔ FIXED 2026-09-05 (TODOS.md MCP-MISSING-WORLD-READ-TOOLS-2026-09-04's own
            // "SEPARATE, MORE IMPORTANT FINDING"): this used to call
            // BlockSpacePathFinder.search(...), the WORSE of tungsten's two block-space
            // engines per docs/NAVIGATION.md's own engine table ("FastPlanner and
            // BlockSpacePathFinder do the same job; the first is correct, the second is not,
            // and the second was never removed when the first arrived"). Every canReach
            // answer this project has ever produced was therefore asking a different, more
            // pessimistic engine than the one that actually drives live navigation
            // (PathFinder.findBlockPath calls FastPlanner.plan(...) directly, confirmed by
            // reading that call site). Swapped to the same call, with the same
            // player.getBlockPos() start FastPlanner's own primary caller uses (no extra
            // "support snap" pre-processing needed -- that was specifically working around
            // BlockSpacePathFinder's own weaker start handling, not a general FastPlanner
            // requirement).
            net.minecraft.util.math.BlockPos start = _mod.getPlayer().getBlockPos();
            net.minecraft.util.math.BlockPos goal = new net.minecraft.util.math.BlockPos(x, y, z);
            final var fStart = start;
            final var fGoal = goal;
            var res = kaptainwutax.tungsten.TungstenConfig.withBreakAllowed(withBreaking,
                    () -> kaptainwutax.tungsten.path.fast.FastPlanner.plan(_mod.getWorld(), fStart, fGoal, 3000L));
            boolean found = !res.isEmpty();
            m.put("found", String.valueOf(found));
            if (found) {
                m.put("pathSize", String.valueOf(res.path.size()));
                int breaks = 0;
                for (var w : res.path) {
                    if (w.toBreak != null) breaks += w.toBreak.size();
                }
                m.put("breaks", String.valueOf(breaks));
                net.minecraft.util.math.BlockPos lastPos = res.path.get(res.path.size() - 1).pos;
                double endDistance = Math.sqrt(lastPos.getSquaredDistance(goal));
                m.put("endDistance", String.format("%.1f", endDistance));
                // res.complete is FastPlanner's own "the plan actually reaches the goal
                // cell" signal -- authoritative, unlike the old endDistance-threshold guess
                // BlockSpacePathFinder's partial-stub behavior forced canReach to make up.
                m.put("reached", String.valueOf(res.complete));
            }
        } catch (Exception e) {
            m.put("error", String.valueOf(e));
        }
        return m;
    }

    public Map<String, String> getBlockAt(int x, int y, int z) {
        Map<String, String> m = new HashMap<>();
        try {
            if (_mod.getWorld() == null) { m.put("error", "no world"); return m; }
            net.minecraft.util.math.BlockPos pos = new net.minecraft.util.math.BlockPos(x, y, z);
            net.minecraft.block.BlockState bs = _mod.getWorld().getBlockState(pos);
            m.put("position", x + ", " + y + ", " + z);
            m.put("block", bs.getBlock().getName().getString().toLowerCase());
            try { m.put("id", net.minecraft.registry.Registries.BLOCK.getId(bs.getBlock()).toString()); } catch (Exception e) {}
            m.put("is_air", String.valueOf(bs.isAir()));
            try { m.put("hardness", String.format("%.2f", bs.getHardness(_mod.getWorld(), pos))); } catch (Exception e) {}
            try { m.put("replaceable", String.valueOf(bs.isReplaceable())); } catch (Exception e) {}
        } catch (Exception e) {
            m.put("error", String.valueOf(e));
        }
        return m;
    }

    /**
     * Solid (non-air) blocks in a cube of the given radius around the bot, with hardness —
     * a local terrain/hardness mini-map (TARGET.md Level 2). radius capped at 5 (payload + token
     * economy: only non-air returned). The agent reasons over it; no hardcoded behavior.
     */
    public List<Map<String, String>> getBlocksAround(int radius) {
        List<Map<String, String>> list = new ArrayList<>();
        try {
            if (_mod.getPlayer() == null || _mod.getWorld() == null) return list;
            int r = Math.max(1, Math.min(radius, 5));
            net.minecraft.util.math.BlockPos c = _mod.getPlayer().getBlockPos();
            for (int dx = -r; dx <= r; dx++)
                for (int dy = -r; dy <= r; dy++)
                    for (int dz = -r; dz <= r; dz++) {
                        net.minecraft.util.math.BlockPos p = c.add(dx, dy, dz);
                        net.minecraft.block.BlockState bs = _mod.getWorld().getBlockState(p);
                        if (bs.isAir()) continue;
                        Map<String, String> m = new HashMap<>();
                        m.put("position", p.getX() + ", " + p.getY() + ", " + p.getZ());
                        m.put("block", bs.getBlock().getName().getString().toLowerCase());
                        try { m.put("hardness", String.format("%.2f", bs.getHardness(_mod.getWorld(), p))); } catch (Exception e) {}
                        list.add(m);
                    }
        } catch (Exception e) {}
        return list;
    }

    /**
     * Top-down SURFACE map around the bot (TARGET.md Level 2/3 — "surface map").
     * For each (dx,dz) column within radius, the HIGHEST non-air block, scanning from
     * bot.y+8 down to bot.y-8. Gives a height + hardness grid: where the ground/roof is,
     * how hard it is to dig, so the agent can walk/dig/build over it. radius capped at 6.
     * Each row: {dx, dz, top_dy (height of surface relative to bot feet, "-" = nothing),
     * block, hardness}. The agent renders/reasons over it; no hardcoded behavior.
     */
    public List<Map<String, String>> getSurfaceMap(int radius) {
        List<Map<String, String>> list = new ArrayList<>();
        try {
            if (_mod.getPlayer() == null || _mod.getWorld() == null) return list;
            int r = Math.max(1, Math.min(radius, 6));
            net.minecraft.util.math.BlockPos c = _mod.getPlayer().getBlockPos();
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    Map<String, String> m = new HashMap<>();
                    m.put("dx", String.valueOf(dx));
                    m.put("dz", String.valueOf(dz));
                    boolean found = false;
                    for (int dy = 8; dy >= -8; dy--) {
                        net.minecraft.util.math.BlockPos p = c.add(dx, dy, dz);
                        net.minecraft.block.BlockState bs = _mod.getWorld().getBlockState(p);
                        if (bs.isAir()) continue;
                        m.put("top_dy", String.valueOf(dy));
                        m.put("block", bs.getBlock().getName().getString().toLowerCase());
                        try { m.put("hardness", String.format("%.2f", bs.getHardness(_mod.getWorld(), p))); } catch (Exception e) {}
                        found = true;
                        break;
                    }
                    if (!found) m.put("top_dy", "-");
                    list.add(m);
                }
        } catch (Exception e) {}
        return list;
    }

    public LinkedHashMap<String, Map<String, String>> getPlayersInfo(int limit, boolean dictFormat) {
        LinkedHashMap<String, Map<String, String>> map = new LinkedHashMap<>();
        for (Map<String, String> playerInfo : getPlayersInfo(limit)) {
            map.put(playerInfo.get("name"), playerInfo);
        }
        return map;
    }

    public String parsePlayersInfoToString(Map<String, Map<String, String>> playersInfo) {
        StringBuilder result = new StringBuilder();

        for (Map.Entry<String, Map<String, String>> entry : playersInfo.entrySet()) {
            String playerName = entry.getKey();
            Map<String, String> playerInfo = entry.getValue();

            String health = playerInfo.get("health");
            String distance = playerInfo.get("distance");
            String item = playerInfo.get("item");
            String groundBlock = playerInfo.get("groundBlock");

            result.append("Name: ").append(playerName)
                    .append(", Health: ").append(health != null ? health : "N/A")
                    .append(", Distance: ").append(distance != null ? distance : "N/A")
                    .append(", Hand item: ").append(item != null ? item : "N/A")
                    .append(", Ground block: ").append(groundBlock != null ? groundBlock : "N/A")
                    .append("\n");
        }

        return result.toString();
    }

    public void setPipeline(String pipelineName) {
        try {
            Pipeline p = Pipeline.valueOf(pipelineName);
            AltoClef.setPipeline(p);
            Debug.logMessage("Pipeline set to: " + pipelineName);
        } catch (IllegalArgumentException e) {
            Debug.logMessage("Unknown pipeline: " + pipelineName);
        }
    }

    /**
     * Execute control actions from Python agent.
     * Receives a dictionary with control states (0 or 1).
     * Example: {"forward": 1, "jump": 0, "attack": 0, "camera": [0.0, 0.0]}
     *
     * @param controlDict Dictionary with button states
     */
    public void executeAgentActions(Map<String, Object> controlDict) {
        executeInNetworkThread(() -> {
            AgentActionButtons.executeActions(_mod, controlDict);
        });
    }

    // ── Low-level orientation & control toolkit ─────────────────────────────────
    // Generic primitives for the python agent: read the open screen / inventory as
    // data, click any slot, select hotbar, look anywhere, use/attack entities,
    // check reach. No game-specific logic here — the agent decides what to do.

    private <T> T onClientThread(java.util.function.Supplier<T> sup, T fallback) {
        try {
            CompletableFuture<T> fut = new CompletableFuture<>();
            MinecraftClient.getInstance().execute(() -> {
                try { fut.complete(sup.get()); } catch (Exception e) { fut.completeExceptionally(e); }
            });
            return fut.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            Debug.logInternal("onClientThread error: " + e.getMessage());
            return fallback;
        }
    }

    private static Map<String, Object> slotEntry(int index, ItemStack st) {
        Map<String, Object> m = new HashMap<>();
        m.put("index", index);
        m.put("empty", st.isEmpty());
        if (!st.isEmpty()) {
            m.put("item", net.minecraft.registry.Registries.ITEM.getId(st.getItem()).toString());
            m.put("name", st.getName().getString());
            m.put("count", st.getCount());
        }
        return m;
    }

    /** Current in-game NICK (offline session username) — for verifying @nick / nick changes. */
    public String getUsername() {
        return AltoClef.getSelfName();
    }

    /** Open screen (chest/server menu/inventory) as data: title + every slot with
     *  item id, display name (server menus put their labels here) and count. */
    public Map<String, Object> getOpenScreen() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.currentScreen == null) {
                out.put("open", false);
                return out;
            }
            out.put("open", true);
            out.put("screen", client.currentScreen.getClass().getSimpleName());
            try { out.put("title", client.currentScreen.getTitle().getString()); } catch (Exception ignored) {}
            List<Map<String, Object>> slots = new ArrayList<>();
            net.minecraft.screen.ScreenHandler h = client.player.currentScreenHandler;
            for (int i = 0; i < h.slots.size(); i++) {
                slots.add(slotEntry(i, h.getSlot(i).getStack()));
            }
            out.put("slots", slots);
            out.put("syncId", h.syncId);
            return out;
        }, Map.of("open", false, "error", "client thread timeout"));
    }

    /** The ordinary client tooltip of one slot of the OPEN screen, read-only: the lines the game
     *  itself would show on hover (name, lore, enchantments, attributes ...), from the vanilla
     *  client-side stack (ItemStack.getTooltip, TooltipType.BASIC). Nothing is clicked or sent.
     *  Server menus write prices, costs and descriptions into the lore, so this is how an agent
     *  reads them instead of guessing from id/name/count.
     *
     *  <p>Checks, in order, each answering ok=false with a reason: a screen is open
     *  ("no screen"); {@code expectedSyncId} (the syncId getOpenScreen returned; pass -1 to skip)
     *  still matches the open window ("syncId changed" -- the server replaced the menu, read it
     *  again); {@code windowSlot} is a slot of that window ("slot out of range").
     *
     *  @return {ok, syncId, revision, windowSlot, empty, item, name, count, lines:[...]}; lines[0]
     *          is the name line as the tooltip shows it. revision changes whenever the server
     *          updates the window's contents. */
    public Map<String, Object> getOpenScreenTooltip(int windowSlot, int expectedSyncId) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.world == null || client.currentScreen == null) {
                out.put("ok", false); out.put("reason", "no screen"); return out;
            }
            net.minecraft.screen.ScreenHandler h = client.player.currentScreenHandler;
            out.put("syncId", h.syncId);
            out.put("revision", h.getRevision());
            if (expectedSyncId >= 0 && h.syncId != expectedSyncId) {
                out.put("ok", false); out.put("reason", "syncId changed"); return out;
            }
            if (windowSlot < 0 || windowSlot >= h.slots.size()) {
                out.put("ok", false); out.put("reason", "slot out of range");
                out.put("slots", h.slots.size()); return out;
            }
            ItemStack st = h.getSlot(windowSlot).getStack();
            out.put("ok", true);
            out.put("windowSlot", windowSlot);
            out.put("empty", st.isEmpty());
            List<String> lines = new ArrayList<>();
            if (!st.isEmpty()) {
                out.put("item", net.minecraft.registry.Registries.ITEM.getId(st.getItem()).toString());
                out.put("name", st.getName().getString());
                out.put("count", st.getCount());
                for (net.minecraft.text.Text line : st.getTooltip(
                        net.minecraft.item.Item.TooltipContext.create(client.world), client.player,
                        net.minecraft.item.tooltip.TooltipType.BASIC)) {
                    lines.add(line.getString());
                }
            }
            out.put("lines", lines);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Full player inventory: 36 main slots + armor + offhand + selected hotbar. */
    public Map<String, Object> getInventoryFull() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var player = MinecraftClient.getInstance().player;
            if (player == null) { out.put("ok", false); return out; }
            var inv = player.getInventory();
            List<Map<String, Object>> main = new ArrayList<>();
            for (int i = 0; i < inv.size(); i++) main.add(slotEntry(i, inv.getStack(i)));
            out.put("slots", main);                       // 0-8 hotbar, 9-35 main, 36-39 armor, 40 offhand
            int sel = adris.altoclef.multiversion.entity.PlayerVer.getSelectedSlot(inv);
            out.put("selectedHotbar", sel);
            out.put("heldItem", slotEntry(sel, player.getMainHandStack()));
            out.put("ok", true);
            return out;
        }, Map.of("ok", false, "error", "client thread timeout"));
    }

    /**
     * Shift-click the personal crafting result only if its registry id still
     * matches. Works while the 2x2 grid is active, including when a task is
     * using it. One click can take several recipes. Returns the local gain,
     * player age and ingredient count. Confirm receipt against server state.
     */
    public Map<String, Object> takePersonalCraft(String expectedId) {
        return onClientThread(() -> {
            var player = MinecraftClient.getInstance().player;
            if (player == null || player.currentScreenHandler != player.playerScreenHandler) {
                return Map.<String, Object>of("ok", false, "reason", "not the personal grid");
            }
            var output = adris.altoclef.util.slots.PlayerSlot.CRAFT_OUTPUT_SLOT;
            var grid = player.playerScreenHandler;
            ItemStack stack = grid.getSlot(output.getWindowSlot()).getStack();
            if (stack.isEmpty() || !net.minecraft.registry.Registries.ITEM.getId(stack.getItem())
                    .toString().equals(expectedId)) {
                return Map.<String, Object>of("ok", false, "reason", "different result");
            }
            var item = stack.getItem();
            var pack = player.getInventory();
            java.util.function.IntSupplier count = () -> java.util.stream.IntStream.range(0, 36)
                    .mapToObj(pack::getStack).filter(s -> s.isOf(item)).mapToInt(ItemStack::getCount).sum();
            int before = count.getAsInt();
            int inputs = 0;
            for (var input : adris.altoclef.util.slots.PlayerSlot.CRAFT_INPUT_SLOTS) {
                if (grid.getSlot(input.getWindowSlot()).hasStack()) inputs++;
            }
            // InventoryBehavior.java:115-130 acts on the selected slot once.
            // Keep the check and click on the same thread to avoid a second
            // recipe being substituted between two gateway calls.
            _mod.getSlotHandler().forceAllowNextSlotAction();
            _mod.getSlotHandler().clickSlot(output, 0, net.minecraft.screen.slot.SlotActionType.QUICK_MOVE);
            int moved = count.getAsInt() - before;
            return Map.<String, Object>of("ok", moved > 0, "moved", moved,
                    "inputs", inputs, "age", player.age, "item", expectedId);
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Click a slot of the CURRENT screen by window index.
     *  button: 0=LMB 1=RMB; action: PICKUP | QUICK_MOVE (shift) | THROW | SWAP. */
    public boolean clickUiSlot(int windowSlot, int button, String action) {
        net.minecraft.screen.slot.SlotActionType type;
        try {
            type = net.minecraft.screen.slot.SlotActionType.valueOf(action.toUpperCase());
        } catch (Exception e) {
            type = net.minecraft.screen.slot.SlotActionType.PICKUP;
        }
        final var ftype = type;
        return Boolean.TRUE.equals(onClientThread(() -> {
            var slot = adris.altoclef.util.slots.Slot.getFromCurrentScreen(windowSlot);
            _mod.getSlotHandler().forceAllowNextSlotAction();
            _mod.getSlotHandler().clickSlot(slot, button, ftype);
            return true;
        }, false));
    }

    /** Robust "click the menu item named X" — the fix for the intermittent
     *  empty-slot reads on headless (the server re-sends the container and a
     *  single getOpenScreen sample can land in an empty window, breaking
     *  name-based navigation and autojoin). Retries the read across ticks
     *  (up to ~timeoutMs) until a slot's display name contains any of the
     *  given substrings (case-insensitive, color codes stripped), then clicks
     *  it. Reuses the same read/click plumbing — one source of truth.
     *  Returns the clicked slot index, or -1 if not found in time. */
    public int clickMenuByName(java.util.List<String> names, int button, String action, int timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(500, timeoutMs);
        net.minecraft.screen.slot.SlotActionType type;
        try { type = net.minecraft.screen.slot.SlotActionType.valueOf(action.toUpperCase()); }
        catch (Exception e) { type = net.minecraft.screen.slot.SlotActionType.PICKUP; }
        final var ftype = type;
        while (System.currentTimeMillis() < deadline) {
            Integer idx = onClientThread(() -> {
                MinecraftClient client = MinecraftClient.getInstance();
                if (client.player == null || client.currentScreen == null) return null;
                var h = client.player.currentScreenHandler;
                for (int i = 0; i < h.slots.size(); i++) {
                    var st = h.getSlot(i).getStack();
                    if (st == null || st.isEmpty()) continue;
                    String nm = st.getName().getString();
                    if (nm == null) continue;
                    String low = nm.toLowerCase();
                    for (String want : names) {
                        if (want != null && low.contains(want.toLowerCase())) return i;
                    }
                }
                return null;
            }, null);
            if (idx != null) {
                final int fi = idx;
                Boolean ok = onClientThread(() -> {
                    var slot = adris.altoclef.util.slots.Slot.getFromCurrentScreen(fi);
                    _mod.getSlotHandler().forceAllowNextSlotAction();
                    _mod.getSlotHandler().clickSlot(slot, button, ftype);
                    return true;
                }, false);
                if (Boolean.TRUE.equals(ok)) return fi;
            }
            try { Thread.sleep(120); } catch (InterruptedException ie) { break; }
        }
        return -1;
    }

    /** Select hotbar slot 0-8. */
    public boolean selectHotbar(int slot) {
        if (slot < 0 || slot > 8) return false;
        return Boolean.TRUE.equals(onClientThread(() -> {
            var player = MinecraftClient.getInstance().player;
            if (player == null) return false;
            adris.altoclef.multiversion.entity.PlayerVer.setSelectedSlot(player.getInventory(), slot);
            return true;
        }, false));
    }

    /** Close any open screen. */
    public boolean closeOpenScreen() {
        return Boolean.TRUE.equals(onClientThread(() -> {
            adris.altoclef.util.helpers.StorageHelper.closeScreen();
            return true;
        }, false));
    }

    /** Absolute look at a world point (eyes follow x,y,z). */
    public boolean lookAt(double x, double y, double z) {
        return Boolean.TRUE.equals(onClientThread(() -> {
            var player = MinecraftClient.getInstance().player;
            if (player == null) return false;
            Rotation rot = LookHelper.getLookRotation(_mod, new Vec3d(x, y, z));
            _mod.getInputControls().forceLook(rot.getYaw(), rot.getPitch());
            return true;
        }, false));
    }

    /** The body's exact pose, read-only: x/y/z (unrounded), yaw/pitch (degrees, vanilla: yaw 0 =
     *  +Z south, 90 = -X west, 180/-180 = -Z north, -90 = +X east), onGround, velocity vx/vy/vz and
     *  horizontal speed, the key BINDING states (the mod's own holds may read false between ticks:
     *  confirm movement by speed/position), and who else is driving the body right now -- navActive,
     *  walker, executor, userTask -- since any of them can turn the yaw during a holdKey. For
     *  checking an aim before acting and a settled position after. */
    public Map<String, Object> getSelfPose() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var mc = MinecraftClient.getInstance();
            var p = mc.player;
            if (p == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            out.put("ok", true);
            out.put("x", p.getX()); out.put("y", p.getY()); out.put("z", p.getZ());
            out.put("yaw", (double) net.minecraft.util.math.MathHelper.wrapDegrees(p.getYaw()));
            out.put("pitch", (double) p.getPitch());
            out.put("onGround", p.isOnGround());
            Vec3d v = p.getVelocity();
            out.put("vx", v.x); out.put("vy", v.y); out.put("vz", v.z);
            // Key BINDING state read between ticks. The mod's own holds (holdKey, the walker) go
            // through a layer that re-applies the input inside the tick, so they may read false
            // here while the body walks (walkdir_test: {} mid-hold, 3 blocks covered). Confirm
            // movement with speed / position, not with these.
            Map<String, Object> keys = new HashMap<>();
            keys.put("forward", mc.options.forwardKey.isPressed());
            keys.put("back", mc.options.backKey.isPressed());
            keys.put("left", mc.options.leftKey.isPressed());
            keys.put("right", mc.options.rightKey.isPressed());
            keys.put("jump", mc.options.jumpKey.isPressed());
            keys.put("sneak", mc.options.sneakKey.isPressed());
            keys.put("sprint", mc.options.sprintKey.isPressed());
            out.put("speed", Math.sqrt(v.x * v.x + v.z * v.z));
            // Contact and the route the walker is following, for entries onto ladders / steps.
            out.put("climbing", p.isClimbing());
            out.put("horizontalCollision", p.horizontalCollision);
            out.put("verticalCollision", p.verticalCollision);
            // Hazard contact as the client sees it (bw-239: a lava death the route did not report):
            // inLava / inWater = the body touches that fluid; onFire = burning now (vanilla's flag,
            // the server's word on a multiplayer client); fireTicks = burn time left as the client counts it.
            out.put("inLava", p.isInLava());
            out.put("inWater", p.isTouchingWater());
            out.put("onFire", p.isOnFire());
            out.put("fireTicks", p.getFireTicks());
            var wwp = kaptainwutax.tungsten.task.BlockPathWalker.getCurrentWaypoint();
            out.put("walkerWaypoint", wwp == null ? null : wwp.getX() + "," + wwp.getY() + "," + wwp.getZ());
            // Is anything else driving right now? An agent's holdKey competes with these for yaw.
            out.put("navActive", kaptainwutax.tungsten.task.FastNavigator.isActive());
            out.put("walker", kaptainwutax.tungsten.task.BlockPathWalker.isRunning());
            out.put("executor", kaptainwutax.tungsten.TungstenModDataContainer.isExecutorRunning());
            out.put("userTask", hasActiveTask());
            out.put("keys", keys);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** A right click on this block USES it (sleep, open, toggle) instead of placing against it;
     *  placing on it needs sneak. */
    private static boolean interactable(net.minecraft.block.BlockState st, net.minecraft.world.World w,
                                        net.minecraft.util.math.BlockPos pos) {
        var b = st.getBlock();
        return b instanceof net.minecraft.block.BedBlock || b instanceof net.minecraft.block.DoorBlock
                || b instanceof net.minecraft.block.TrapdoorBlock || b instanceof net.minecraft.block.FenceGateBlock
                || b instanceof net.minecraft.block.ButtonBlock || b instanceof net.minecraft.block.LeverBlock
                || b instanceof net.minecraft.block.CraftingTableBlock || b instanceof net.minecraft.block.NoteBlock
                || b instanceof net.minecraft.block.RepeaterBlock || b instanceof net.minecraft.block.ComparatorBlock
                || b instanceof net.minecraft.block.AnvilBlock || b instanceof net.minecraft.block.BlockWithEntity
                || st.createScreenHandlerFactory(w, pos) != null;
    }

    /** What tungsten's builder (BlockPlaceHelper.drainQueue) decides about placing at {@code target}
     *  against {@code against}, step by step, read-only: canPlaceAgainst, its face point (baritone
     *  attemptToPlaceABlock:822-824), the rotation from its aim origin, rayTraceTowards (the same call
     *  it makes), and whether it would accept the face. The same with the aim taken from the camera
     *  the ray starts at, and both origins -- the A/B for "aim from the standing eye, ray from the
     *  camera" when crouched (live bw153: sneak held, 4 cells with a clear face, all deferNoFace). */
    private static Map<String, Object> builderAim(PlayerEntity p, net.minecraft.world.World w,
                                                  net.minecraft.util.math.BlockPos target,
                                                  net.minecraft.util.math.BlockPos against) {
        Map<String, Object> m = new HashMap<>();
        boolean considers = kaptainwutax.tungsten.helpers.RealPlacement.canPlaceAgainst(w, against);
        m.put("considers", considers);
        if (!considers) return m;
        Vec3d head = kaptainwutax.tungsten.path.movements.RotationHelper.playerHead(p);
        Vec3d camera = p.getCameraPosVec(1.0F);
        m.put("aimOrigin", String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", head.x, head.y, head.z));
        m.put("rayOrigin", String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", camera.x, camera.y, camera.z));
        m.put("originGapY", Math.round((head.y - camera.y) * 1000) / 1000.0);
        double reach = kaptainwutax.tungsten.path.movements.RotationHelper.blockReachDistance(p);
        var current = kaptainwutax.tungsten.path.movements.RotationHelper.playerRotations(p);
        net.minecraft.util.math.Direction dir = null;
        for (var d : net.minecraft.util.math.Direction.values()) if (target.offset(d).equals(against)) dir = d;
        if (dir == null) return m;
        var pts = kaptainwutax.tungsten.helpers.BlockPlaceHelper.candidateAimPoints(w, against, dir);
        for (var origin : new Object[][]{{"accepted", head}, {"acceptedFromCamera", camera}}) {
            int firstOk = -1;
            String firstHit = null;
            for (int i = 0; i < pts.length; i++) {
                var rot = kaptainwutax.tungsten.path.movements.RotationHelper.calcRotationFromVec3d((Vec3d) origin[1], pts[i], current);
                var res = kaptainwutax.tungsten.path.movements.RotationHelper.rayTraceTowards(p, rot, reach);
                boolean ok = res instanceof net.minecraft.util.hit.BlockHitResult bhr
                        && res.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                        && bhr.getBlockPos().equals(against) && bhr.getBlockPos().offset(bhr.getSide()).equals(target);
                if (firstHit == null) {
                    firstHit = res instanceof net.minecraft.util.hit.BlockHitResult b2 && res.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                            ? b2.getBlockPos().getX() + "," + b2.getBlockPos().getY() + "," + b2.getBlockPos().getZ() + "/" + b2.getSide().asString()
                            : "nothing";
                }
                if (ok) { firstOk = i; break; }
            }
            m.put((String) origin[0], firstOk >= 0);
            if ("accepted".equals(origin[0])) {
                m.put("acceptedPoint", firstOk);           // index into the face's points, 0 = centre
                m.put("points", pts.length);
                m.put("centreRayHit", firstHit);
            }
        }
        return m;
    }

    /** The point at the centre of {@code side} of the block at {@code n}, on its OUTLINE shape (a bed's
     *  top is at 9/16, a bottom slab's at 1/2), or null when the block has no outline. */
    private static Vec3d faceCentre(net.minecraft.world.World w, net.minecraft.util.math.BlockPos n,
                                    net.minecraft.util.math.Direction side) {
        var shape = w.getBlockState(n).getOutlineShape(w, n);
        if (shape.isEmpty()) return null;
        var bb = shape.getBoundingBox().offset(n);
        double cx = (bb.minX + bb.maxX) / 2, cy = (bb.minY + bb.maxY) / 2, cz = (bb.minZ + bb.maxZ) / 2;
        switch (side) {
            case UP: return new Vec3d(cx, bb.maxY, cz);
            case DOWN: return new Vec3d(cx, bb.minY, cz);
            case EAST: return new Vec3d(bb.maxX, cy, cz);
            case WEST: return new Vec3d(bb.minX, cy, cz);
            case SOUTH: return new Vec3d(cx, cy, bb.maxZ);
            default: return new Vec3d(cx, cy, bb.minZ);
        }
    }

    /**
     * READ-ONLY, from where the body stands now: can each target cell take a block, and if not, why?
     * For every cell it asks the same vanilla ray the click would use (world.raycast, OUTLINE shapes,
     * no fluids) from the eye to the centre of each face a neighbour offers the cell, within
     * player.getBlockInteractionRange(). Nothing is aimed, clicked or sent. Written for the live
     * builder receipts where a batch ended with 0 placed and only deferNoFace / blockedByOwnBody,
     * which say neither WHICH face nor WHAT was in the way.
     *
     * @param cells "x,y,z" strings (max 16)
     * @return {ok, eye, reach, cells:[{cell, block, replaceable, verdict, entities:[...], faces:[{support,
     *         block, side, facing, distance, inReach, ray:{hit, side} or "clear", interactable}]}]}.
     *         verdict, first that applies: occupied_by_block (not replaceable) | entity_in_cell (an
     *         entity box -- self marked -- overlaps the cell) | no_support (no neighbour has an outline
     *         to click) | placeable (a facing, in-reach face with a clear ray to a non-interactable
     *         support) | interactable_face_needs_sneak (only such faces are on interactable blocks:
     *         beds, doors, containers) | out_of_reach (facing and clear, beyond the range) |
     *         occluded (facing and in reach, the ray hits something else first) | back_faces_only
     *         (every support face points away from the eye, e.g. a top face seen from below).
     */
    public Map<String, Object> placeTargetsDiagnostic(List<String> cells) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var mc = MinecraftClient.getInstance();
            var p = mc.player;
            var w = mc.world;
            if (p == null || w == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            Vec3d eye = p.getEyePos();
            double reach = p.getBlockInteractionRange();
            out.put("ok", true);
            out.put("eye", String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", eye.x, eye.y, eye.z));
            out.put("reach", reach);
            List<Map<String, Object>> res = new ArrayList<>();
            int n = 0;
            for (String c : cells == null ? List.<String>of() : cells) {
                if (n++ >= 16) break;
                Map<String, Object> r = new HashMap<>();
                r.put("cell", c);
                String[] q = String.valueOf(c).trim().split("\\s*,\\s*");
                net.minecraft.util.math.BlockPos t;
                try {
                    t = new net.minecraft.util.math.BlockPos(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
                } catch (Exception e) { r.put("verdict", "bad_cell"); res.add(r); continue; }
                var ts = w.getBlockState(t);
                r.put("block", net.minecraft.registry.Registries.BLOCK.getId(ts.getBlock()).toString());
                r.put("replaceable", ts.isReplaceable());
                // entities whose box overlaps the cell (a placed block would intersect them)
                var cellBox = new net.minecraft.util.math.Box(t);
                List<String> ents = new ArrayList<>();
                if (p.getBoundingBox().intersects(cellBox)) ents.add("self");
                for (var e : w.getOtherEntities(p, cellBox)) {
                    if (e.isSpectator() || !e.isAlive()) continue;
                    if (e instanceof net.minecraft.entity.ItemEntity) continue;      // items do not block placement
                    ents.add(net.minecraft.registry.Registries.ENTITY_TYPE.getId(e.getType()).getPath()
                            + (e instanceof PlayerEntity ? ":" + e.getName().getString() : ""));
                }
                r.put("entities", ents);
                List<Map<String, Object>> faces = new ArrayList<>();
                boolean anyFace = false, anyFacing = false, anyClear = false, anyClearInReach = false,
                        placeable = false, sneakOnly = false;
                for (var dir : net.minecraft.util.math.Direction.values()) {
                    var nb = t.offset(dir);                     // the support, on this side of the cell
                    var side = dir.getOpposite();               // its face that touches the cell
                    Vec3d fp = faceCentre(w, nb, side);
                    var ns = w.getBlockState(nb);
                    if (fp == null || ns.isReplaceable()) continue;
                    anyFace = true;
                    Map<String, Object> f = new HashMap<>();
                    f.put("support", nb.getX() + "," + nb.getY() + "," + nb.getZ());
                    f.put("block", net.minecraft.registry.Registries.BLOCK.getId(ns.getBlock()).toString());
                    f.put("side", side.asString());
                    Vec3d nrm = new Vec3d(side.getOffsetX(), side.getOffsetY(), side.getOffsetZ());
                    boolean facing = eye.subtract(fp).dotProduct(nrm) > 1e-4;
                    double dist = eye.distanceTo(fp);
                    boolean inReach = dist <= reach;
                    boolean inter = interactable(ns, w, nb);
                    f.put("facing", facing);
                    f.put("distance", Math.round(dist * 100) / 100.0);
                    f.put("inReach", inReach);
                    f.put("interactable", inter);
                    if (facing) {
                        anyFacing = true;
                        // Past the face, into the support: a ray that ENDS on the surface can come back
                        // MISS (measured: an open floor face read "hit nothing", hence a false occluded).
                        Vec3d through = fp.add(fp.subtract(eye).normalize().multiply(0.1));
                        var hit = w.raycast(new net.minecraft.world.RaycastContext(eye, through,
                                net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
                                net.minecraft.world.RaycastContext.FluidHandling.NONE, p));
                        boolean clear = hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                                && hit.getBlockPos().equals(nb) && hit.getSide() == side;
                        if (clear) {
                            f.put("ray", "clear");
                            anyClear = true;
                            if (inReach) {
                                anyClearInReach = true;
                                if (inter) sneakOnly = true; else placeable = true;
                            }
                        } else {
                            Map<String, Object> h = new HashMap<>();
                            if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
                                var hb = hit.getBlockPos();
                                h.put("hit", hb.getX() + "," + hb.getY() + "," + hb.getZ());
                                h.put("hitBlock", net.minecraft.registry.Registries.BLOCK.getId(w.getBlockState(hb).getBlock()).toString());
                                h.put("side", hit.getSide().asString());
                            } else {
                                h.put("hit", "nothing");
                            }
                            f.put("ray", h);
                        }
                    }
                    f.put("builderAim", builderAim(p, w, t, nb));
                    faces.add(f);
                }
                r.put("faces", faces);
                String verdict;
                if (!ts.isReplaceable()) verdict = "occupied_by_block";
                else if (!ents.isEmpty()) verdict = "entity_in_cell";
                else if (!anyFace) verdict = "no_support";
                else if (placeable) verdict = "placeable";
                else if (sneakOnly) verdict = "interactable_face_needs_sneak";
                else if (anyClear && !anyClearInReach) verdict = "out_of_reach";
                else if (anyFacing) verdict = "occluded";
                else verdict = "back_faces_only";
                r.put("verdict", verdict);
                res.add(r);
            }
            out.put("cells", res);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /**
     * READ-ONLY: the cell the body stands in, and the ways out of it. For a body boxed in by blocks
     * placed around it (live bw-102: feet (-152.3,53,313.7) inside a defence, every route "partial"
     * ending at the feet cell). Per horizontal direction: walk (feet and head cells free, floor under),
     * step_up (one block at feet level with two free cells above it and head room above the body),
     * drop (feet and head free, no floor: a fall), blocked. Plus up (two free cells above the head).
     * @return {ok, feetCell, standable (floor under, feet and head free), exits:{north,south,east,west,up},
     *         enclosed (no walk / step_up / drop / up exit)}.
     */
    public Map<String, Object> getOriginStatus() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var mc = MinecraftClient.getInstance();
            var p = mc.player;
            var w = mc.world;
            if (p == null || w == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            net.minecraft.util.math.BlockPos f = kaptainwutax.tungsten.path.movements.RotationHelper.playerFeet(p);
            java.util.function.Predicate<net.minecraft.util.math.BlockPos> free =
                    b -> w.getBlockState(b).getCollisionShape(w, b).isEmpty();
            java.util.function.Predicate<net.minecraft.util.math.BlockPos> floor =
                    b -> !w.getBlockState(b).getCollisionShape(w, b).isEmpty();
            boolean standable = free.test(f) && free.test(f.up()) && floor.test(f.down());
            out.put("ok", true);
            out.put("feetCell", f.getX() + "," + f.getY() + "," + f.getZ());
            out.put("pos", String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", p.getX(), p.getY(), p.getZ()));
            out.put("standable", standable);
            out.put("feetFree", free.test(f));
            out.put("headFree", free.test(f.up()));
            Map<String, Object> exits = new HashMap<>();
            boolean any = false;
            for (var d : new net.minecraft.util.math.Direction[]{net.minecraft.util.math.Direction.NORTH,
                    net.minecraft.util.math.Direction.SOUTH, net.minecraft.util.math.Direction.EAST,
                    net.minecraft.util.math.Direction.WEST}) {
                var c = f.offset(d);
                String e;
                if (free.test(c) && free.test(c.up())) e = floor.test(c.down()) ? "walk" : "drop";
                else if (!free.test(c) && free.test(c.up()) && free.test(c.up(2)) && free.test(f.up(2))) e = "step_up";
                else e = "blocked";
                if (!e.equals("blocked")) any = true;
                exits.put(d.asString(), e);
            }
            boolean up = free.test(f.up(2)) && free.test(f.up(3));
            exits.put("up", up ? "open" : "blocked");
            out.put("exits", exits);
            out.put("enclosed", !any && !up);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Look straight at a player/entity by name. */
    public boolean lookAtPlayer(String playerName) {
        return Boolean.TRUE.equals(onClientThread(() -> {
            PlayerEntity p = getEntity(playerName);
            if (p == null) return false;
            Vec3d aim = LookHelper.getOptimalAimPoint(_mod, p);
            Rotation rot = LookHelper.getLookRotation(_mod, aim);
            _mod.getInputControls().forceLook(rot.getYaw(), rot.getPitch());
            return true;
        }, false));
    }

    /** Relative camera turn by degrees. (doubles: py4j maps python numbers to double) */
    public boolean rotateCamera(double dYaw, double dPitch) {
        return Boolean.TRUE.equals(onClientThread(() -> {
            var player = MinecraftClient.getInstance().player;
            if (player == null) return false;
            _mod.getInputControls().forceLook((float) (player.getYaw() + dYaw),
                    (float) Math.max(-90.0, Math.min(90.0, player.getPitch() + dPitch)));
            return true;
        }, false));
    }

    private static kaptainwutax.tungsten.path.movements.Input inputByName(String name) {
        switch (name.toLowerCase()) {
            case "forward": return kaptainwutax.tungsten.path.movements.Input.MOVE_FORWARD;
            case "back": return kaptainwutax.tungsten.path.movements.Input.MOVE_BACK;
            case "left": return kaptainwutax.tungsten.path.movements.Input.MOVE_LEFT;
            case "right": return kaptainwutax.tungsten.path.movements.Input.MOVE_RIGHT;
            case "jump": return kaptainwutax.tungsten.path.movements.Input.JUMP;
            case "sneak": return kaptainwutax.tungsten.path.movements.Input.SNEAK;
            case "sprint": return kaptainwutax.tungsten.path.movements.Input.SPRINT;
            case "attack": return kaptainwutax.tungsten.path.movements.Input.CLICK_LEFT;
            case "use": return kaptainwutax.tungsten.path.movements.Input.CLICK_RIGHT;
            default: return null;
        }
    }

    /** Tap a control once: forward/back/left/right/jump/sneak/sprint/attack/use. */
    public boolean tapKey(String name) {
        var input = inputByName(name);
        if (input == null) return false;
        return Boolean.TRUE.equals(onClientThread(() -> {
            _mod.getInputControls().tryPress(input);
            return true;
        }, false));
    }

    /**
     * tapKey with a receipt, for measuring rather than acting differently: the same single press,
     * plus what happened to it at the call. Returns {ok, input, accepted (false = suppressed: the
     * same input was already pressed this tick and waits for its release -- tapKey reports true
     * either way), suppressedBy ("none" / "waitingForRelease"), tick (client world time),
     * crosshairAtCall {type MISS/BLOCK/ENTITY/NONE, entityId/entityType/entityName/distance or
     * pos/side}, dispatchSeq (pass to getInputDispatches to read the attack this press produced)}.
     * For "attack" the dispatch itself happens on the next client tick, in vanilla's doAttack.
     */
    public Map<String, Object> tapKeyReceipt(String name) {
        var input = inputByName(name);
        if (input == null) return Map.of("ok", false, "reason", "unknown input: " + name);
        return onClientThread(() -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            Map<String, Object> out = new HashMap<>();
            out.put("ok", true);
            out.put("input", name);
            out.put("dispatchSeq", adris.altoclef.control.AttackDispatchLog.lastSeq());
            out.put("tick", mc.world == null ? -1L : mc.world.getTime());
            out.put("crosshairAtCall", adris.altoclef.control.AttackDispatchLog.describe(mc.crosshairTarget));
            boolean accepted = _mod.getInputControls().tryPress(input);
            out.put("accepted", accepted);
            out.put("suppressedBy", accepted ? "none" : "waitingForRelease");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /**
     * One vanilla attack press, only at a named target -- a guard, never an extra action. At the call
     * (client thread) the crosshair must be on the entity with UUID {@code targetUuid} and, with
     * {@code requireOtherTeam}, that entity must be a player whose vanilla scoreboard team differs
     * from ours (both teams present). Then the same single press tapKey makes is given, and the SAME
     * check runs again at the head of vanilla's doAttack on the tick it consumes the press; if it
     * fails there, that one attack is cancelled. Reasons (suppressedBy here, refusedBy in
     * getInputDispatches): notInGame, gui, cooldown (vanilla's attack timer > 0: it would refuse),
     * noTarget, targetMismatch (call) / targetChanged (dispatch), teamUnknown, ally,
     * waitingForRelease; at dispatch also delayed (the press reached doAttack more than 3 client ticks
     * late: cancelled, never let through) -- and if vanilla throws the press away (a screen opened, a
     * world change: KeyBinding.unpressAll) the guard goes with it, logged as guard "dropped",
     * refusedBy "pressCleared". The guard belongs to the press, not to a time window: it never
     * lets an unchecked attack through. Returns tapKeyReceipt's fields plus targetUuid, requireOtherTeam,
     * attackCooldown and attackStrength (vanilla's swing charge 0..1, information only). Read
     * getInputDispatches(dispatchSeq) after a tick: guard passed/refused and refusedBy. tapKey and
     * tapKeyReceipt are unchanged and unguarded.
     */
    public Map<String, Object> tapAttackGuarded(String targetUuid, boolean requireOtherTeam) {
        return onClientThread(() -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            Map<String, Object> out = new HashMap<>();
            out.put("ok", true);
            out.put("input", "attack");
            out.put("targetUuid", targetUuid == null ? "none" : targetUuid);
            out.put("requireOtherTeam", requireOtherTeam);
            out.put("dispatchSeq", adris.altoclef.control.AttackDispatchLog.lastSeq());
            out.put("tick", mc.world == null ? -1L : mc.world.getTime());
            out.put("crosshairAtCall", adris.altoclef.control.AttackDispatchLog.describe(mc.crosshairTarget));
            int cd = ((adris.altoclef.mixins.AttackCooldownAccessor) mc).altoclef$getAttackCooldown();
            out.put("attackCooldown", cd);
            out.put("attackStrength", mc.player == null ? 0.0 : (double) mc.player.getAttackCooldownProgress(0.5f));
            String why = adris.altoclef.control.AttackDispatchLog.verdict(mc, targetUuid, requireOtherTeam, cd, false);
            if (why != null) {
                out.put("accepted", false);
                out.put("suppressedBy", why);
                return out;
            }
            adris.altoclef.control.AttackDispatchLog.arm(targetUuid, requireOtherTeam, mc.world.getTime());
            boolean accepted = _mod.getInputControls().tryPress(kaptainwutax.tungsten.path.movements.Input.CLICK_LEFT);
            if (!accepted) adris.altoclef.control.AttackDispatchLog.disarm();
            out.put("accepted", accepted);
            out.put("suppressedBy", accepted ? "none" : "waitingForRelease");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /**
     * Read-only: vanilla's player-input attacks (MinecraftClient.doAttack -- a pressed attack key,
     * from tapKey/holdKey or a human) with seq > sinceSeq, oldest first, at most limit (<= 0: 64).
     * Each: seq, tick, cooldown and refusedByCooldown (cooldown > 0: vanilla did nothing with the
     * press), crosshair at dispatch (as in tapKeyReceipt) -- what an unrefused press attacked: an
     * ENTITY, a BLOCK started, or a MISS swing -- and vanillaReturn (doAttack's raw value: true only
     * when a block began breaking, false for entity hits and misses alike). Whether damage landed is
     * the server's call. Automatic combat does not pass
     * through doAttack and is not listed. Returns {ok, lastSeq, dispatches}.
     */
    public Map<String, Object> getInputDispatches(int sinceSeq, int limit) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            out.put("ok", true);
            out.put("lastSeq", adris.altoclef.control.AttackDispatchLog.lastSeq());
            out.put("dispatches", adris.altoclef.control.AttackDispatchLog.since(sinceSeq, limit));
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Hold a control for ms milliseconds (released by a scheduled client task). */
    public boolean holdKey(String name, int ms) {
        var input = inputByName(name);
        if (input == null) return false;
        Boolean started = onClientThread(() -> {
            _mod.getInputControls().hold(input);
            return true;
        }, false);
        if (!Boolean.TRUE.equals(started)) return false;
        new Thread(() -> {
            try { Thread.sleep(Math.max(20, Math.min(ms, 10000))); } catch (InterruptedException ignored) {}
            MinecraftClient.getInstance().execute(() -> _mod.getInputControls().release(input));
        }, "holdKey-release").start();
        return true;
    }

    /** Right-click (use=true) or left-click (use=false) an entity by name —
     *  looks at it first, fails honestly if out of reach. */
    public Map<String, Object> interactEntity(String playerName, boolean use) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            PlayerEntity p = getEntity(playerName);
            if (p == null) { out.put("ok", false); out.put("reason", "entity not found"); return out; }
            if (!LookHelper.canHitEntity(_mod, p)) {
                out.put("ok", false); out.put("reason", "out of reach");
                out.put("distance", MinecraftClient.getInstance().player.distanceTo(p));
                return out;
            }
            Vec3d aim = LookHelper.getOptimalAimPoint(_mod, p);
            Rotation rot = LookHelper.getLookRotation(_mod, aim);
            _mod.getInputControls().forceLook(rot.getYaw(), rot.getPitch());
            if (use) {
                var res = MinecraftClient.getInstance().interactionManager
                        .interactEntity(MinecraftClient.getInstance().player, p, net.minecraft.util.Hand.MAIN_HAND);
                out.put("result", res.toString());
            } else {
                _mod.getControllerExtras().attack(p, true);
                out.put("result", "attacked");
            }
            out.put("ok", true);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** A physical mouse click via the KEY path (works headless, unlike the
     *  interactionManager wrapper). "left"=attack/break, "right"=use/interact,
     *  "middle"=pick block. One-frame press, auto-released by the altoclef tick.
     *  Aim first (lookAt/rotateCamera); vanilla routes the click to whatever is
     *  under the crosshair (block, entity, item frame…). Single source of truth
     *  is InputControls — no duplicated press logic. */
    public Map<String, Object> mouseClick(String button) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            String b = button == null ? "left" : button.toLowerCase();
            switch (b) {
                case "left" -> _mod.getInputControls().tryPress(kaptainwutax.tungsten.path.movements.Input.CLICK_LEFT);
                case "right" -> _mod.getInputControls().tryPress(kaptainwutax.tungsten.path.movements.Input.CLICK_RIGHT);
                case "middle" -> {
                    var k = client.options.pickItemKey;
                    k.setPressed(true);
                    net.minecraft.client.option.KeyBinding.onKeyPressed(k.getDefaultKey());
                    // released next tick by the client's own key handling
                }
                default -> { out.put("ok", false); out.put("reason", "button must be left/right/middle"); return out; }
            }
            out.put("ok", true);
            out.put("button", b);
            var t = client.crosshairTarget;
            out.put("hit", t == null ? "NONE" : t.getType().toString());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Click at pixel coordinates inside the currently OPEN GUI screen (menus,
     *  sign editors, custom plugin GUIs) — Screen.mouseClicked/Released in the
     *  scaled GUI space. For inventory SLOTS use clickUiSlot (don't duplicate).
     *  x/y are scaled-GUI pixels; read them off getScreenshot then divide by
     *  the GUI scale, or pass raw and set scaled=false to auto-convert. */
    public Map<String, Object> screenClickAt(double x, double y, String button, boolean scaled) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            net.minecraft.client.gui.screen.Screen s = client.currentScreen;
            if (s == null) { out.put("ok", false); out.put("reason", "no screen open"); return out; }
            double sx = x, sy = y;
            if (!scaled) {
                double f = client.getWindow().getScaleFactor();
                sx = x / f; sy = y / f;
            }
            int btn = switch (button == null ? "left" : button.toLowerCase()) {
                case "right" -> 1; case "middle" -> 2; default -> 0; };
            // Screen.mouseClicked's signature churns across MC versions
            // (1.21.11 wraps args in a Click record). Dispatch reflectively to
            // the (double,double,int) overload where it exists; degrade cleanly
            // otherwise (inventory GUIs should use clickUiSlot regardless).
            try {
                java.lang.reflect.Method mc2 = findMouse(s, "mouseClicked");
                java.lang.reflect.Method mr = findMouse(s, "mouseReleased");
                if (mc2 == null) {
                    out.put("ok", false);
                    out.put("reason", "screen click unsupported on this MC version — use clickUiSlot for inventory slots");
                    out.put("screen", s.getClass().getSimpleName());
                    return out;
                }
                mc2.setAccessible(true);
                mc2.invoke(s, sx, sy, btn);
                if (mr != null) { mr.setAccessible(true); mr.invoke(s, sx, sy, btn); }
            } catch (Throwable t) {
                out.put("ok", false); out.put("reason", "click failed: " + t); return out;
            }
            out.put("ok", true);
            out.put("screen", s.getClass().getSimpleName());
            out.put("at", String.format("%.0f,%.0f", sx, sy));
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Find a Screen mouse method taking (double,double,int) regardless of
     *  which MC version's signature it is. Null if this version uses the
     *  Click-record form (wired later). */
    private static java.lang.reflect.Method findMouse(Object screen, String name) {
        for (java.lang.reflect.Method m : screen.getClass().getMethods()) {
            if (!m.getName().equals(name)) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3 && p[0] == double.class && p[1] == double.class && p[2] == int.class) {
                return m;
            }
        }
        return null;
    }

    /** Right-click whatever ENTITY is currently under the crosshair (item
     *  frames, armor stands, mobs, lobby menu entities) — an interactEntity
     *  packet, not interactItem. Aim with lookAt first. Rotating a captcha
     *  item frame is exactly this. Returns the ActionResult + entity type. */
    public Map<String, Object> interactCrosshairEntity() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.interactionManager == null) {
                out.put("ok", false); out.put("reason", "not in game"); return out;
            }
            var hit = client.crosshairTarget;
            if (!(hit instanceof net.minecraft.util.hit.EntityHitResult ehr)) {
                out.put("ok", false);
                out.put("reason", "no entity under crosshair — lookAt it first");
                return out;
            }
            net.minecraft.entity.Entity target = ehr.getEntity();
            var res = client.interactionManager.interactEntity(
                    client.player, target, net.minecraft.util.Hand.MAIN_HAND);
            client.player.swingHand(net.minecraft.util.Hand.MAIN_HAND);
            out.put("ok", true);
            out.put("result", res.toString());
            out.put("entityType", target.getType().toString());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Can I reach/hit this entity from here? Distance + verdict. */
    public Map<String, Object> reachability(String playerName) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            PlayerEntity p = getEntity(playerName);
            var me = MinecraftClient.getInstance().player;
            if (p == null || me == null) { out.put("exists", false); return out; }
            out.put("exists", true);
            out.put("distance", me.distanceTo(p));
            out.put("canHit", LookHelper.canHitEntity(_mod, p));
            out.put("inRange", _mod.getControllerExtras().inRange(p));
            return out;
        }, Map.of("exists", false, "error", "client thread timeout"));
    }

    /** Right-click with the held item (use compass/menu items) — direct
     *  interactionManager call, works headless where key emulation does not. */
    public Map<String, Object> useHeldItem() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.interactionManager == null) {
                out.put("ok", false);
                out.put("reason", "not in game");
                return out;
            }
            var res = client.interactionManager.interactItem(client.player, net.minecraft.util.Hand.MAIN_HAND);
            out.put("ok", true);
            out.put("result", res.toString());
            out.put("held", slotEntry(-1, client.player.getMainHandStack()));
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** PLACE the held block against the block face under the crosshair — a REAL block-place
     *  interaction (interactionManager.interactBlock), NOT interactItem (useHeldItem). Aim at a
     *  block face first (lookAt). Touches NO inventory, so it WORKS on anti-cheat servers that
     *  cancel altoclef's inventory slot actions (where @place/PlaceBlockNearbyTask gets stuck).
     *  The block must already be the HELD item (selectHotbar to its hotbar slot first).
     *  Returns count_before/after (after = before-1 means a block was placed) + the ActionResult. */
    public Map<String, Object> placeBlockLooking() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.interactionManager == null) {
                out.put("ok", false); out.put("reason", "not in game"); return out;
            }
            var hit = client.crosshairTarget;
            if (!(hit instanceof net.minecraft.util.hit.BlockHitResult bhr)
                    || hit.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) {
                out.put("ok", false);
                out.put("reason", "no block under crosshair — lookAt a block face first");
                return out;
            }
            int before = client.player.getMainHandStack().getCount();
            var res = client.interactionManager.interactBlock(
                    client.player, net.minecraft.util.Hand.MAIN_HAND, bhr);
            client.player.swingHand(net.minecraft.util.Hand.MAIN_HAND);
            out.put("ok", true);
            out.put("result", res.toString());
            out.put("target", bhr.getBlockPos().toShortString());
            out.put("side", bhr.getSide().toString());
            out.put("held", client.player.getMainHandStack().getItem().toString());
            out.put("count_before", before);
            out.put("count_after", client.player.getMainHandStack().getCount());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Place a block AT world position (x,y,z) — the atomic building primitive
     *  (TODO block 7). Auto-selects a placeable block from the hotbar (unless
     *  one is already held), finds a solid neighbour to click against, aims at
     *  the shared face and interactBlocks so the new block lands in the target
     *  cell. Player must already be within reach (~4.5); tungsten pathfinding
     *  to get in range is the physics-integration layer on top. Returns the
     *  supporting side + whether the target cell became non-air. */
    public Map<String, Object> placeBlockAt(int x, int y, int z) {
        return onClientThread(() -> placeBlockAtRaw(x, y, z),
                Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Placement core — MUST be called ON the client thread. Shared by
     *  placeBlockAt() (wraps onClientThread) and fillSelection() (already on
     *  the client thread), so the placing logic stays single-source and we
     *  never nest onClientThread (nesting deadlocks the render thread). */
    private Map<String, Object> placeBlockAtRaw(int x, int y, int z) {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || client.interactionManager == null) {
                out.put("ok", false); out.put("reason", "not in game"); return out;
            }
            var world = client.player.getEntityWorld();
            net.minecraft.util.math.BlockPos target = new net.minecraft.util.math.BlockPos(x, y, z);
            if (!world.getBlockState(target).isReplaceable()) {
                out.put("ok", false); out.put("reason", "target not replaceable (already occupied)"); return out;
            }
            // protection policy (protected areas / claims / altoclef place-avoiders)
            if (!kaptainwutax.tungsten.path.PlaceRules.canPlace(world, target)) {
                out.put("ok", false); out.put("reason", "placing denied (protected area)"); return out;
            }
            // ensure a placeable block is held (else pick the first block item in the hotbar)
            if (!(client.player.getMainHandStack().getItem() instanceof net.minecraft.item.BlockItem)) {
                int found = -1;
                for (int i = 0; i < 9; i++) {
                    if (client.player.getInventory().getStack(i).getItem() instanceof net.minecraft.item.BlockItem) { found = i; break; }
                }
                if (found < 0) { out.put("ok", false); out.put("reason", "no block item in hotbar"); return out; }
                adris.altoclef.multiversion.entity.PlayerVer.setSelectedSlot(client.player.getInventory(), found);
            }
            // find a solid neighbour to place against; aim at the shared face
            net.minecraft.util.math.Vec3d eye = client.player.getEyePos();
            for (net.minecraft.util.math.Direction dir : net.minecraft.util.math.Direction.values()) {
                net.minecraft.util.math.BlockPos support = target.offset(dir);
                if (world.getBlockState(support).isAir()
                        || world.getBlockState(support).getCollisionShape(world, support).isEmpty()) continue;
                // the face of `support` that borders target points opposite to dir
                net.minecraft.util.math.Direction side = dir.getOpposite();
                net.minecraft.util.math.Vec3d faceCenter = net.minecraft.util.math.Vec3d.ofCenter(support)
                        .add(net.minecraft.util.math.Vec3d.of(side.getVector()).multiply(0.5));
                if (eye.squaredDistanceTo(faceCenter) > 5.0 * 5.0) continue;
                // aim there and place against the crosshair block
                net.minecraft.util.math.Vec3d d = faceCenter.subtract(eye);
                // Humanized aim via the vanilla mouse pipeline (changeLookDirection,
                // pixel-quantized) — never setYaw/setPitch, which anti-cheats flag.
                // One-shot call, so apply the delta immediately (mouse-like packet).
                float wantYaw = (float) Math.toDegrees(-Math.atan2(d.x, d.z));
                float wantPitch = (float) Math.toDegrees(-Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
                double sens = client.options.getMouseSensitivity().getValue();
                double f = sens * 0.6 + 0.2;
                double sensScale = f * f * f * 8.0;
                double degPerPixel = sensScale * 0.15;
                double dPitchDeg = net.minecraft.util.math.MathHelper.wrapDegrees(wantPitch - client.player.getPitch());
                double dYawDeg = net.minecraft.util.math.MathHelper.wrapDegrees(wantYaw - client.player.getYaw());
                client.player.changeLookDirection(
                        Math.round(dYawDeg / degPerPixel) * sensScale,
                        Math.round(dPitchDeg / degPerPixel) * sensScale);
                // THE LAST FORGED PLACEMENT IN THE PROJECT DIED HERE. What stood on this line
                // built a BlockHitResult out of the face centre and sent it — a packet claiming a
                // click the player had not made, on a face the camera had not yet reached. The
                // camera was turned one line above and the raytrace only agrees a frame later, so
                // the claim was not merely unverified, it was usually false. Three other sites did
                // the same and were fixed on 2026-07-30; this one was missed because it lives in
                // the py4j surface rather than in tungsten.
                //
                // Now: aim, then ask the game where the player is ACTUALLY looking
                // (RealPlacement.readyToPlace -> a live raytrace, baritone's
                // MovementHelper.attemptToPlaceABlock:840-851), and place with THAT hit through
                // the shared rate gate, so this lever cannot out-place a human either.
                var realHit = kaptainwutax.tungsten.helpers.RealPlacement.readyToPlace(client, target);
                if (realHit == null) {
                    out.put("ok", false);
                    out.put("reason", "aim has not converged on " + target.toShortString()
                            + " — the crosshair is not on a face that would fill it");
                    out.put("support", support.toShortString());
                    out.put("side", side.toString());
                    out.put("placed", false);
                    return out;
                }
                boolean sent = kaptainwutax.tungsten.helpers.BlockPlaceHelper.tryPlace(realHit);
                out.put("ok", true);
                out.put("sent", sent);
                out.put("cooldown", !sent);   // rate gate: one place per 4 ticks, as in vanilla
                out.put("support", support.toShortString());
                out.put("side", side.toString());
                out.put("placed", !world.getBlockState(target).isAir());
                return out;
            }
            out.put("ok", false); out.put("reason", "no reachable supporting face");
            return out;
    }

    /** Epic sneak-bridge: extend a floor of placed blocks across a gap in a
     *  cardinal direction ("north"/"south"/"east"/"west", or "" to infer from
     *  facing) for `blocks` blocks. Needs a block item in hand/hotbar. Ticks
     *  autonomously; poll bridgePlaced()/bridgeActive(). (TODO 7.2) */
    public boolean bridgeForward(String direction, int blocks) {
        try {
            net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                    kaptainwutax.tungsten.task.BridgeTask.start(direction, blocks));
            return true;
        } catch (Exception e) { return false; }
    }
    /** Godbridge TOWARD a target position (bedwars: bridge to enemy island). */
    public boolean bridgeTo(int x, int y, int z) {
        try {
            net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                    kaptainwutax.tungsten.task.BridgeTask.startTo(x, y, z));
            return true;
        } catch (Exception e) { return false; }
    }
    public boolean bridgeActive() { return kaptainwutax.tungsten.task.BridgeTask.isActive(); }
    public int bridgePlaced() { return kaptainwutax.tungsten.task.BridgeTask.getPlaced(); }

    /** Pillar up to Y by placing blocks under self (#46). Equip a block first. */
    public boolean pillarTo(int y) {
        try {
            net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                    kaptainwutax.tungsten.task.PillarTask.startTo(y));
            return true;
        } catch (Exception e) { return false; }
    }

    /**
     * G83 bench hook: one click on a window slot of the current screen, then {@code packets}
     * server updates that all carry the pre-click stack (the burst a full inventory sync
     * produces). Returns "ban=<ms>" -- how long clicks on that slot are dropped afterwards.
     */
    public String debugSlotRevertBurst(int windowSlot, int packets) {
        try {
            long ms = net.minecraft.client.MinecraftClient.getInstance().submit(() ->
                    AltoClef.getInstance().getSlotHandler().debugRevertBurst(windowSlot, packets))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
            return "ban=" + ms;
        } catch (Exception e) { return "error=" + e; }
    }

    /** G83: how long clicks on a window slot of the current screen are still dropped (ms). */
    public String slotBanRemainingMs(int windowSlot) {
        try {
            long ms = net.minecraft.client.MinecraftClient.getInstance().submit(() ->
                    AltoClef.getInstance().getSlotHandler().banRemainingMs(windowSlot))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
            return "ban=" + ms;
        } catch (Exception e) { return "error=" + e; }
    }
    /**
     * Refuse to BREAK anything inside a cube, from now until the bot is told otherwise.
     *
     * <p>WHAT IT IS FOR. On a server with land claims the agent often knows a region is protected
     * before the bot has wasted a swing finding out -- a spawn area, someone's base, a plot border.
     * The mod already has the machinery (the survival chain installs exactly this when it believes a
     * break was refused); it simply had no lever the agent could pull. This is the lever: the agent
     * decides WHERE, the mod enforces it.
     *
     * <p>WHAT IT DOES NOT DO. It does not expire on its own and it does not stack -- installing a
     * new region REPLACES the previous one, because this uses the single "extra" avoid slot rather
     * than the push/pop stack. Clear it with {@link #allowBreakingAnywhere()}. A task ending also
     * clears it when {@code clearBansOnTaskEnd} is on, which is the point of that flag.
     *
     * <p>SECOND USE, and the reason it exists today: it makes a rare bug testable on demand. The
     * temporary ban leaking between runs needs a ban to have been installed in an earlier run, which
     * needs a break to have FAILED -- and on a clean arena breaks do not fail, so an A/B waits for a
     * trigger the course never produces. With this the trigger is caused rather than awaited: install
     * a region, end the task, and read whether the next task inherits it.
     *
     * @return the region and the resulting predicate count, so the caller can verify it applied
     *         rather than assume -- a setting that silently fails to apply is how an A/B ends up
     *         measuring a build against itself.
     */
    public Map<String, Object> avoidBreakingRegion(int x, int y, int z, int radius) {
        final net.minecraft.util.math.BlockPos centre =
                new net.minecraft.util.math.BlockPos(x, y, z);
        final int r = Math.max(0, radius);
        _mod.getBehaviour().avoidBlockBreakingExtra(pos ->
                Math.abs(pos.getX() - centre.getX()) <= r
                        && Math.abs(pos.getY() - centre.getY()) <= r
                        && Math.abs(pos.getZ() - centre.getZ()) <= r);
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("centre", x + "," + y + "," + z);
        out.put("radius", r);
        out.put("predicatesNow", adris.altoclef.settings.AltoClefSettings.avoidPredCount);
        return out;
    }

    /** Drop the region installed by {@link #avoidBreakingRegion}. Safe when none is installed. */
    public Map<String, Object> allowBreakingAnywhere() {
        _mod.getBehaviour().resetAvoidBlockBreakingExtra();
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("predicatesNow", adris.altoclef.settings.AltoClefSettings.avoidPredCount);
        return out;
    }

    /**
     * The prefix tungsten commands are typed with, e.g. ";" for {@code ;goto}.
     *
     * <p>An agent (or a bench course) driving tungsten by chat has to know this, and until now the
     * only way to get it was to hardcode the character and hope -- {@code stopPathing} reads it
     * from {@code TungstenMod.getCommandPrefix()} on the Java side, but nothing exposed it. A
     * hardcoded prefix is a silent failure the day it changes: the chat line simply is not a
     * command any more, and nothing reports that.
     */
    public String tungstenPrefix() {
        return kaptainwutax.tungsten.TungstenMod.getCommandPrefix();
    }

    public boolean pillarActive() { return kaptainwutax.tungsten.task.PillarTask.isActive(); }

    /**
     * Is a slime crossing running right now? A crossing is one manoeuvre — hold heading and
     * sprint across a whole chain of bounces — so it cannot be read off the walker's state.
     * Exposed here because the in-game chat is not a reliable channel for this: on the bounce
     * course the physics search floods it and the client reports "Chat overflow, message
     * dropped" dozens of times a run, so a task's log line going missing proves nothing.
     */
    public boolean slimeCrossActive() { return kaptainwutax.tungsten.task.SlimeBounceTask.isActive(); }

    /** How many times the walker's BFS tick ran — zero means the walker never drove at all. */
    public int walkerBfsTicks() { return kaptainwutax.tungsten.task.BlockPathWalker.bfsTicks; }

    /** How many times the walker saw a waypoint standing on slime (the crossing trigger). */
    public int walkerSlimeWpSeen() { return kaptainwutax.tungsten.task.BlockPathWalker.slimeWpSeen; }

    /** Swings that landed while falling, i.e. CRITS (+50% damage), and total swings. The
     *  ratio is the only honest way to tell whether crit timing works: the previous attempt
     *  at this shipped a helper with zero callers and no way to see that. */
    /** Where the punk task actually spends its ticks: called, inactive, no target, holding
     *  because the target is over void, in combat, or (re)starting the chase. */
    /** Context of the first few sub-2hp hits attributed to our swings: size, ms since the
     *  swing, the target's fall distance, whether it was on the ground, and how far away. */
    /** Causes of every sub-2hp hit THIS client took, straight from vanilla's DamageSource. */
    public String smallHitCauses() {
        return kaptainwutax.tungsten.combat.DamageWatch.smallHitCauses();
    }

    /** Shapes of the route edges the movement queue had to truncate, commonest first.
     *  Read as dx,dy,dz -- whatever tops this list is the movement class worth writing next. */
    public String noClassShapes() {
        return kaptainwutax.tungsten.path.movements.MovementQueue.noClassShapes();
    }

    /**
     * WHERE THE COARSE GUIDE LEADS AGAINST WHERE THE PHYSICS ACTUALLY STOPS.
     *
     * <p>One line per search that ended with no route while it still held a guide, newest last:
     * the guide's length, the index the physics reached along it, the body and frontier positions,
     * how far the guide's own end sits from the goal, and the hop the physics never crossed with
     * the blocks below/at/above both of its ends.
     *
     * <p>Call it after a stall to answer "does the guide point somewhere the physics cannot step",
     * which counters alone cannot: guide length and reached-index only mean anything paired.
     */
    public String guideDump() {
        return kaptainwutax.tungsten.path.PathFinder.gvpDumpText();
    }

    /** The shapes (dx,dy,dz) of those un-crossed hops, commonest first. "END" means the physics
     *  walked the whole guide and the guide itself stopped short of the goal. */
    public String guideHopShapes() {
        return kaptainwutax.tungsten.path.PathFinder.gvpHopDump();
    }

    /** Who released MOVE_FORWARD while the close walk was driving, commonest first. */
    public String forwardStealers() {
        return adris.altoclef.control.InputControls.forwardStealers();
    }

    /** What the close walk was up against when the body stopped moving. */
    public String blockedScenes() {
        return adris.altoclef.tasks.movement.GetToEntityTask.blockedScenes();
    }

    public String chipScenes() {
        return adris.altoclef.chains.MobDefenseChain.chipScenes();
    }

    public String punkStats() {
        var P = kaptainwutax.tungsten.task.PunkPlayerTask.class;
        // edgeSneak/edgeAir separate the two ways a duel ends in the void: the guard firing on the
        // ground, versus being near the edge AIRBORNE where sneak holds nothing. allround dies to
        // `fell out of the world` thirteen times a run and this is how we tell which one it is.
        return String.format("called=%d inactive=%d noTarget=%d voidHold=%d combat=%d approachRestart=%d armedEarly=%d"
                        + " edgeSneak=%d edgeAir=%d edgeSkipExec=%d",
                kaptainwutax.tungsten.task.PunkPlayerTask.pCalled,
                kaptainwutax.tungsten.task.PunkPlayerTask.pInactive,
                kaptainwutax.tungsten.task.PunkPlayerTask.pNoTarget,
                kaptainwutax.tungsten.task.PunkPlayerTask.pVoidHold,
                kaptainwutax.tungsten.task.PunkPlayerTask.pCombat,
                kaptainwutax.tungsten.task.PunkPlayerTask.pApproach,
                kaptainwutax.tungsten.task.PunkPlayerTask.pArmedEarly,
                kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeSneak,
                kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeAir,
                kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeSkipExec);
    }

    /** Chase telemetry: ticks the follow task got, ticks it actually steered, and the gates
     *  that ate the rest (leap owning the body, the post-bail cooldown, no line of sight). */
    public String chaseStats() {
        var F = kaptainwutax.tungsten.task.FollowEntityTask.class;
        return String.format("called=%d inactive=%d active=%d | reached=%d steer=%d leap=%d cooldown=%d losBlocked=%d",
                kaptainwutax.tungsten.task.FollowEntityTask.tickCalled,
                kaptainwutax.tungsten.task.FollowEntityTask.tickInactive,
                kaptainwutax.tungsten.task.FollowEntityTask.tickActive,
                kaptainwutax.tungsten.task.FollowEntityTask.followTicks,
                kaptainwutax.tungsten.task.FollowEntityTask.steerTicks,
                kaptainwutax.tungsten.task.FollowEntityTask.leapTicks,
                kaptainwutax.tungsten.task.FollowEntityTask.cooldownTicks,
                kaptainwutax.tungsten.task.FollowEntityTask.losBlocked);
    }

    /** How often combat asked "is forward safe" and how often the edge guard said no. */
    /** Combat closing telemetry: ticks it WANTED to close, ticks the request was made after
     *  the edge test, and ticks it actually reached the keys after arbitration. */
    public String closeStats() {
        return String.format("wanted=%d asked=%d pressed=%d inReach=%d nearReach=%d lastDist=%.2f",
                kaptainwutax.tungsten.combat.CombatController.fwdWanted,
                kaptainwutax.tungsten.combat.CombatController.fwdAsked,
                kaptainwutax.tungsten.combat.CombatController.fwdPressed,
                kaptainwutax.tungsten.combat.CombatController.inReachTicks,
                kaptainwutax.tungsten.combat.CombatController.nearReachTicks,
                kaptainwutax.tungsten.combat.CombatController.lastDist);
    }

    public int dirAsked() { return kaptainwutax.tungsten.combat.CombatController.dirAsked; }

    /**
     * The tick-by-tick fight trace: one line per tick, oldest first, with distance, the keys that
     * actually reached the game, whether the dodge was driving, the running control counters and
     * the safety stage.
     *
     * <p>Empty unless {@code combatTrace} is pinned. The control counters are RUNNING TOTALS and
     * are meant to be diffed between consecutive lines -- see CombatTrace for why a per-tick flag
     * could not be used here.
     */
    public String combatTrace() { return kaptainwutax.tungsten.combat.CombatTrace.dump(); }
    public int dirBlockedFwd() { return kaptainwutax.tungsten.combat.CombatController.dirBlockedFwd; }

    /** Which trigger gate refuses the swing, counted rather than sampled. */
    public String gateStats() {
        var T = kaptainwutax.tungsten.combat.TriggerBot.class;
        var C = kaptainwutax.tungsten.combat.CombatController.class;
        int ga = kaptainwutax.tungsten.combat.TriggerBot.gAngle;
        int gr = kaptainwutax.tungsten.combat.TriggerBot.gReach;
        int gp = kaptainwutax.tungsten.combat.TriggerBot.gPassed;
        return String.format("total=%d click=%d cd=%d reach=%d ready=%d/%d/%d/%d held=%d/%d/%d wait=%d/%d angle=%d los=%d passed=%d"
                        + " | chargeMean=%.3f critWindowSwings=%d crits=%d weaponMean=%.2f noWeapon=%d deferred=%d"
                        + " | angleMean=%.1f angleMax=%.1f (thr 40) reachMean=%.2f reachMax=%.2f (thr 3.0)"
                        + " | aim: enemy=%d brake=%d reposition=%d(narrow=%d/lethalWp%d danger=%d(pred%.1f/true%.1f/flat%d/fly%.1f/land%d) escape=%d imm=%d forced=%d timer=%d) path=%d none=%d bowYield=%d bowGaveBack=%d bowNoDraw=%d drawMove=%d/%d meleeBow=%d/%d fightTicks=%d",
                kaptainwutax.tungsten.combat.TriggerBot.gTotal,
                kaptainwutax.tungsten.combat.TriggerBot.gClick,
                kaptainwutax.tungsten.combat.TriggerBot.gCooldown,
                kaptainwutax.tungsten.combat.TriggerBot.gReach,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFar,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyNear,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFarDodging,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFarWalking,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFarFwdHeld,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFarSprintHeld,
                kaptainwutax.tungsten.combat.TriggerBot.gReadyFarStrafeHeld,
                kaptainwutax.tungsten.combat.TriggerBot.gNotReadyFar,
                kaptainwutax.tungsten.combat.TriggerBot.gNotReadyNear,
                kaptainwutax.tungsten.combat.TriggerBot.gAngle,
                kaptainwutax.tungsten.combat.TriggerBot.gLos,
                kaptainwutax.tungsten.combat.TriggerBot.gPassed,
                gp == 0 ? 0.0 : kaptainwutax.tungsten.combat.TriggerBot.gSwingChargeSum / gp,
                kaptainwutax.tungsten.combat.TriggerBot.gSwingCritWindow,
                kaptainwutax.tungsten.combat.TriggerBot.lifetimeCrits,
                gp == 0 ? 0.0 : kaptainwutax.tungsten.combat.TriggerBot.gSwingWeaponSum / gp,
                kaptainwutax.tungsten.combat.TriggerBot.gSwingNoWeapon,
                kaptainwutax.tungsten.combat.TriggerBot.gSwingDeferred,
                ga == 0 ? 0.0 : kaptainwutax.tungsten.combat.TriggerBot.gAngleSum / ga,
                kaptainwutax.tungsten.combat.TriggerBot.gAngleMax,
                gr == 0 ? 0.0 : kaptainwutax.tungsten.combat.TriggerBot.gReachDistSum / gr,
                kaptainwutax.tungsten.combat.TriggerBot.gReachDistMax,
                kaptainwutax.tungsten.combat.CombatController.aimEnemy,
                kaptainwutax.tungsten.combat.CombatController.aimBrake,
                kaptainwutax.tungsten.combat.CombatController.aimReposition,
                kaptainwutax.tungsten.combat.SafetySystem.rpNarrow,
                kaptainwutax.tungsten.combat.SafetySystem.rpNarrowLethalWp,
                kaptainwutax.tungsten.combat.SafetySystem.rpDanger,
                kaptainwutax.tungsten.combat.SafetySystem.rpDanger == 0 ? 0.0
                        : kaptainwutax.tungsten.combat.SafetySystem.rpDangerPredSum
                                / kaptainwutax.tungsten.combat.SafetySystem.rpDanger,
                kaptainwutax.tungsten.combat.SafetySystem.rpDanger == 0 ? 0.0
                        : kaptainwutax.tungsten.combat.SafetySystem.rpDangerTrueSum
                                / kaptainwutax.tungsten.combat.SafetySystem.rpDanger,
                kaptainwutax.tungsten.combat.SafetySystem.rpDangerOnFlat,
                kaptainwutax.tungsten.combat.SafetySystem.rpDanger == 0 ? 0.0
                        : kaptainwutax.tungsten.combat.SafetySystem.rpDangerFlySum
                                / kaptainwutax.tungsten.combat.SafetySystem.rpDanger,
                kaptainwutax.tungsten.combat.SafetySystem.kbLandedOnSurface,
                kaptainwutax.tungsten.combat.SafetySystem.rpEscape,
                kaptainwutax.tungsten.combat.SafetySystem.rpImminent,
                kaptainwutax.tungsten.combat.SafetySystem.rpForcedNarrow,
                kaptainwutax.tungsten.combat.SafetySystem.rpForcedTimer,
                kaptainwutax.tungsten.combat.CombatController.aimPath,
                kaptainwutax.tungsten.combat.CombatController.aimNone,
                kaptainwutax.tungsten.combat.CombatController.aimYieldedToBow,
                kaptainwutax.tungsten.task.BowShooter.aimReleasedTooClose,
                kaptainwutax.tungsten.task.BowShooter.declinedClosing,
                kaptainwutax.tungsten.task.BowShooter.drawTicksMoving,
                kaptainwutax.tungsten.task.BowShooter.drawTicksStill,
                kaptainwutax.tungsten.combat.TriggerBot.gMeleeWithBow,
                kaptainwutax.tungsten.combat.TriggerBot.gMeleeArmed,
                kaptainwutax.tungsten.combat.CombatController.fightTicks);
    }

    /**
     * Read or write a tungsten runtime flag, and get the RESULTING value back.
     *
     * <p>Pass {@code value == null} to read. Returns {@code "<name>=<value>"} on success, or
     * {@code "unknown:<name>"} if no such field exists — so a caller can TELL whether the lever
     * moved. That return value is the whole point: the {@code @set} command reports failure only
     * into the in-game chat, and an experiment driven over py4j never sees it. Four interleaved
     * A/B batches in one session were run against a flag that was never applied, each came back
     * flat, and each flat result was read as evidence about the code rather than about the lever.
     *
     * <p>Runtime only — nothing is written to disk, so every run starts from the compiled default.
     *
     * @param name  field name on {@code TungstenConfig}, e.g. {@code chaseUsesQueue}
     * @param value new value as text ({@code "true"}, {@code "12"}), or null to just read
     */
    public String tungstenSetting(String name, String value) {
        Object cfg = kaptainwutax.tungsten.TungstenConfig.get();
        // ANSWER WITH THE FIELD THAT WAS ACTUALLY RESOLVED, NOT THE NAME THAT WAS ASKED FOR.
        // findSettingField falls back to a substring match and returns the FIRST hit in
        // declaration order, so "combatWindMouseWindDist" lands on "combatWindMouseWind". Echoing
        // the caller's name made a mis-resolved write look like a clean one — and the test
        // runner's --pin guard compares against exactly this string, so it would have confirmed
        // a pin that hit the wrong field. Now a typo reads back under the other field's name and
        // the guard fires.
        var field = adris.altoclef.util.helpers.SettingsReflectionHelper
                .findSettingField(cfg.getClass(), name);
        if (field.isEmpty()) {
            return "unknown:" + name;
        }
        String resolved = field.get().getName();
        // AN EMPTY VALUE IS A READ, NOT A WRITE OF "".
        // It used to be a write: "" is not null, so it reached setSetting and a boolean field
        // parsed it as FALSE. Calling this with "" to ask what a flag currently is therefore
        // SILENTLY TURNED THAT FLAG OFF and handed back "name=false" -- an answer the caller
        // then reasonably believed. It cost a contaminated run tonight: probing three combat
        // flags in the middle of a fight disabled the trigger bot, the movement controller and
        // the saver, and the "false" that came back was read as a finding about the engine
        // rather than as damage the probe had just done. Reading a lever must never move it.
        if (value != null && !value.isEmpty() && !adris.altoclef.util.helpers.SettingsReflectionHelper
                .setSetting(cfg, resolved, value)) {
            return "unsettable:" + resolved;
        }
        var got = adris.altoclef.util.helpers.SettingsReflectionHelper.getSetting(cfg, resolved);
        return got.isPresent() ? resolved + "=" + got.get() : "unknown:" + name;
    }

    /** Every settable tungsten runtime flag and its current value, one per line. */
    public String tungstenSettings() {
        StringBuilder sb = new StringBuilder();
        for (var s : adris.altoclef.util.helpers.SettingsReflectionHelper
                .getSettableFields(kaptainwutax.tungsten.TungstenConfig.get())) {
            sb.append(s).append(System.lineSeparator());
        }
        return sb.toString();
    }

    /**
     * ZERO EVERY ENGINE TELEMETRY COUNTER — the entry point a bench calls before it measures.
     *
     * <p>Each of these is a plain static that nothing resets, so what {@code placeStats()} and
     * {@code execState()} print is a sum over the CONTAINER's lifetime — dozens of scenarios —
     * while being read as if it described one run. Two conclusions have already been withdrawn
     * for exactly that reason. Every counter below is write-only in the engine ({@code x++}), so
     * zeroing them cannot change behaviour.
     */
    public java.util.Map<String, Object> resetRunCounters() {
        // A run reset must clear the gate that BLOCKS navigation, not just the
        // counters that describe it: the barren streak refuses every path after two
        // barren locks and used to survive into the next course.
        adris.altoclef.util.helpers.TungstenHelper.reset();
        adris.altoclef.tasks.entity.EndermanShelterTask.resetShelterTargets();
        adris.altoclef.chains.FoodChain.eatStarts = 0;
        kaptainwutax.tungsten.task.FastNavigator.navDigN = 0;
        kaptainwutax.tungsten.task.FastNavigator.navDigMsSum = 0;
        kaptainwutax.tungsten.task.FastNavigator.navDigResumeMsSum = 0;
        adris.altoclef.chains.FoodChain.eatAborts = 0;
        var q = kaptainwutax.tungsten.path.movements.MovementQueue.class;   // for the reader
        kaptainwutax.tungsten.path.movements.MovementQueue.qStarted = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qSteps = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qSuccess = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qUnreachable = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTimeout = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTicks = 0;
        // The nav-branch tallies zero here too, or they are container-lifetime sums wearing a
        // per-run label: three runs in a row reported pdNoVec=238 while pdEnter climbed, and the
        // only thing that ever really zeroed them was a client restart on redeploy.
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdEnter = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNotPrimary = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPillar = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdBridge = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStuckGiveUp = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdWalking = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNear = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityReleased = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityWandered = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNoGoal = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFinished = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNoVec = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyToTungsten = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyDeclined = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyPath = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStallWalker = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStallReset = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdQueueTooShort = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearBusy = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearFind = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanning = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanGiveUp = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanNoReset = 0;
        kaptainwutax.tungsten.path.PathExecutor.execArrived = 0;
        kaptainwutax.tungsten.path.PathExecutor.execRanOut = 0;
        kaptainwutax.tungsten.path.PathExecutor.replayLiveChecks = 0;
        kaptainwutax.tungsten.path.PathExecutor.replayLiveUnsafe = 0;
        kaptainwutax.tungsten.path.PathExecutor.replayLiveRefused = 0;
        kaptainwutax.tungsten.path.PathExecutor.replayLiveMaxNanos = 0;
        // THE PUNK TALLIES WERE NEVER RESET, so every punkStats() ever read was a container-lifetime
        // sum wearing a per-run label — the exact failure the note fifteen lines above describes for
        // the nav branch. It matters right now: allround's `voidHold=406` was read as "this run held
        // 406 times", and it is not that. Reset them with everything else.
        kaptainwutax.tungsten.task.PunkPlayerTask.pCalled = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pInactive = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pNoTarget = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pVoidHold = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pCombat = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pApproach = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pLastKnown = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeSneak = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeAir = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.pEdgeSkipExec = 0;
        // A COUNTER WITHOUT A KNOWN ZERO IS NOT A MEASUREMENT — three conclusions died to that
        // tonight. These land here the same day they are born.
        kaptainwutax.tungsten.combat.SafetySystem.rpNarrow = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpNarrowLethalWp = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpDanger = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpDangerPredSum = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpDangerTrueSum = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpDangerOnFlat = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpDangerFlySum = 0;
        kaptainwutax.tungsten.combat.SafetySystem.kbLandedOnSurface = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpEscape = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpImminent = 0;
        kaptainwutax.tungsten.combat.SafetySystem.rpForcedNarrow = 0;
        kaptainwutax.tungsten.combat.CombatController.hurtTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.hurtAdvancing = 0;
        kaptainwutax.tungsten.combat.CombatController.hurtBackingOff = 0;
        kaptainwutax.tungsten.combat.CombatController.controlTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.cqEntry = 0;
        kaptainwutax.tungsten.combat.CombatController.cqTookFromPursue = 0;
        kaptainwutax.tungsten.combat.CombatTrace.reset();
        kaptainwutax.tungsten.combat.CombatController.cqNoLos = 0;
        kaptainwutax.tungsten.combat.SafetySystem.losCalls = 0;
        kaptainwutax.tungsten.combat.SafetySystem.losClosest = 0;
        kaptainwutax.tungsten.combat.SafetySystem.losSample = 0;
        kaptainwutax.tungsten.combat.SafetySystem.losNone = 0;
        kaptainwutax.tungsten.path.PathExecutor.execTicks = 0;
        kaptainwutax.tungsten.path.PathExecutor.execSprintTicks = 0;
        kaptainwutax.tungsten.path.PathExecutor.execYieldMiner = 0;
        kaptainwutax.tungsten.path.PathExecutor.execDigYieldMiner = 0;
        adris.altoclef.control.Nav.oreCoalSeen = 0;
        adris.altoclef.control.Nav.oreIronSeen = 0;
        adris.altoclef.control.Nav.oreSample = 0;
        adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask.sleepDeclined = 0;
        adris.altoclef.control.Nav.oreCoalNearest = -1;
        adris.altoclef.control.Nav.oreIronNearest = -1;
        adris.altoclef.tasks.movement.GetToEntityTask.nearLockDropped = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbTick = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachMove = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachWater = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachPillager = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachNear = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachFar = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachDistSum = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNearTick = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNearNoReach = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNearAirborne = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNearHungry = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNearUnsafe = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetAir = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbLeafCleared = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedSelfFloor = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedUnclearable = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbStepOver = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbNoRetreat = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedNoReach = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbApproachStalled = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBestDistTenths = Integer.MAX_VALUE;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetsSeen = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetsReached = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbReachGoal = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBuilderYield = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbBuildHeldStuck = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgTick = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBigOpen = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgInvOpen = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgNoScreen = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgSent = 0;
        adris.altoclef.tasks.CraftInInventoryTask.ciTick = 0;
        adris.altoclef.tasks.CraftInInventoryTask.ciCollect = 0;
        adris.altoclef.tasks.CraftInInventoryTask.ciReceive = 0;
        adris.altoclef.tasks.CraftInInventoryTask.ciGridStranded = 0;
        adris.altoclef.chains.MobDefenseChain.mdPriorityCalls = 0;
        adris.altoclef.chains.MobDefenseChain.mdWon = 0;
        adris.altoclef.chains.MobDefenseChain.mdFlee = 0;
        adris.altoclef.chains.MobDefenseChain.mdFight = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet0 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet1 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet2 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet3 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet4 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet5 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet6 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet7 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet8 = 0;
        adris.altoclef.chains.MobDefenseChain.mdRet9 = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgCalls = 0;
        kaptainwutax.tungsten.combat.CombatController.rimAtBackTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.reachTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.nearTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.reachDrawingTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.nearDrawingTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.reachSprintTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.reachAwayTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeIdleInactive = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeIdleNoThreat = 0;
        kaptainwutax.tungsten.task.RunAwayTask.clientTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.nearThreatTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillNearThreatTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillExecutorTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillSearchTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillNobodyTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillMoveQueueTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillKeysDownTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillTouchingThreatTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillMaxRadius = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stillRadiusSum = 0;
        kaptainwutax.tungsten.task.RunAwayTask.stalledSeenAfterGuard = 0;
        kaptainwutax.tungsten.task.RunAwayTask.keysDownAfterGuardTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.hitDistMax = 0;
        kaptainwutax.tungsten.task.RunAwayTask.hitDistSum = 0;
        kaptainwutax.tungsten.task.RunAwayTask.hitDistN = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeSprintTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeAtRimTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintBowTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintOtherTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintTurningTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintUnexplained = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintHungryTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintSneakTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintCollideTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeCollideWithThreatTicks = 0;
        kaptainwutax.tungsten.task.RunAwayTask.fleeCollideMaxRadius = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbThrowMax = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbThrowSum = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbThrowN = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbThrowOverRadius = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbImpulseMax = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbImpulseSum = 0;
        kaptainwutax.tungsten.combat.VoidGuard.kbImpulseN = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgFallOnset = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgFallHurt = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgFallSprint = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgFallAfterEdge = 0;
        kaptainwutax.tungsten.combat.VoidGuard.vgEdgeSeen = 0;
        adris.altoclef.control.SlotHandler.shIssued = 0;
        adris.altoclef.control.SlotHandler.shDropped = 0;
        adris.altoclef.control.SlotHandler.shBlacklisted = 0;
        adris.altoclef.chains.PlayerInteractionFixChain.fixKeptCursor = 0;
        adris.altoclef.control.SlotHandler.shUnresolvedKept = 0;
        adris.altoclef.control.SlotHandler.shThrown = 0;
        adris.altoclef.chains.GameMenuTaskChain.gmDisconnect = 0;
        adris.altoclef.chains.GameMenuTaskChain.gmReconnectSet = 0;
        adris.altoclef.chains.GameMenuTaskChain.gmGuardBlocked = 0;
        adris.altoclef.chains.GameMenuTaskChain.gmConnectCalled = 0;
        adris.altoclef.control.SlotHandler.shLastBlacklistedSlot = -1;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgOutputReady = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgCraftable = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgNotCraftable = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBookCraftable = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBookNone = 0;
        adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgTooSmallGrid = 0;
        kaptainwutax.tungsten.path.movements.RotationHelper.rayLeaves = 0;
        kaptainwutax.tungsten.path.movements.RotationHelper.rayOtherBlock = 0;
        kaptainwutax.tungsten.path.movements.RotationHelper.rayMiss = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qLost = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qStatusFail = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qRefused = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qShort = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qVetoed = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qNoClass = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qParkour = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qAdmitMismatch = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qPrepTicks = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qRunTicks = 0;
        kaptainwutax.tungsten.path.movements.Movement.blindPrepGaveUp = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qNullRoute = 0;
        // ⛔ THESE WERE NEVER ZEROED, AND THEY ARE THE ONES EVERY ROUTE QUESTION IS ASKED WITH.
        // qRefused, qShort and qNoClass reset here; qStarted and qSteps did not, so they counted
        // from the moment the client launched. Any per-run reading of them was really a lifetime
        // average -- which is how 'steps per route start' came to be quoted as 1.00 against 2.37
        // between two classes of run when neither number belonged to a run at all. Same hole for
        // qNullEdge, which had already been quoted once per route start before being dropped for
        // an unrelated reason. Reset what the tools read, or the tools measure the session.
        kaptainwutax.tungsten.path.movements.MovementQueue.qStarted = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qSteps = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qSuccess = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qUnreachable = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTimeout = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTicks = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qBurnedInPlace = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qNullEdge = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qStuckNoMove = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTeleported = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.walkerYieldedToMiner = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.walkerYieldedToExecutor = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.tickOff = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.tickBfs = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.tickDir = 0;
        kaptainwutax.tungsten.task.FastNavigator.navWatchdogUngagged = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPlannedFromStaleTail = 0;
        kaptainwutax.tungsten.path.movements.MovementDiagonal.diagonalWalled = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.walkerHoleHeld = 0;
        kaptainwutax.tungsten.task.FastNavigator.navBridgeRescued = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qExpandedCells = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qExpandedRuns = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qExpandRefused = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qRebased = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbFarRetried = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbFarCondemned = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.gridCornerRefused = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qUnreachReplan = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qOffRoute = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qExpandNoFloor = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qExpandSample = "-";
        kaptainwutax.tungsten.path.PathFinder.searchGaveUp = 0;
        kaptainwutax.tungsten.path.PathFinder.searchGaveUpSalvaged = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcTick = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcNewPursuit = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcRetryOld = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcHold = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcWander = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcNone = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcSame = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcGaveUp = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcClockReset = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcResetJumpCm = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcMoving = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStill = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcGaveUpIdle = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStillNear = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStillFar = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcFilled = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcShort = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcFromOutput = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcWait = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcInFlight = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcSlotSwitched = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.toolSwaps = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTicks = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderMovedCm = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderCheckOk = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderCheckTrip = 0;
        adris.altoclef.control.InputControls.clearForwardStealers();
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderFailPeak = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderResetDenied = 0;
        adris.altoclef.control.Nav.stallWhyLock = 0;
        adris.altoclef.control.Nav.stallWhySearch = 0;
        adris.altoclef.control.Nav.stallWhyExec = 0;
        adris.altoclef.control.Nav.stallWhyQueue = 0;
        adris.altoclef.control.Nav.stallWhyWalker = 0;
        adris.altoclef.control.Nav.stallExecBreak = 0;
        adris.altoclef.control.Nav.stallExecPlace = 0;
        adris.altoclef.control.Nav.stallExecReplay = 0;
        adris.altoclef.control.Nav.stallExecArmed = 0;
        adris.altoclef.control.Nav.stallExecIdxStuck = 0;
        adris.altoclef.control.Nav.stallExecWorkSeen = 0;
        adris.altoclef.control.Nav.stallExecWorkBlind = 0;
        adris.altoclef.control.Nav.stallExecMining = 0;
        adris.altoclef.control.Nav.stallExecQueuedOnly = 0;
        adris.altoclef.control.Nav.stallExecPlacingOnly = 0;
        kaptainwutax.tungsten.path.PathExecutor.mineHits = 0;
        kaptainwutax.tungsten.path.PathExecutor.mineNoProgress = 0;
        adris.altoclef.control.InputControls.clearAttackStealers();
        adris.altoclef.chains.MobDefenseChain.fireReleaseSkipped = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOnTarget = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOffTarget = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakAimedElsewhere = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakAimedAtNothing = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakAbortTimeout = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakAbortReach = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakReachNear = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakReachMid = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakReachFar = 0;
        kaptainwutax.tungsten.path.PathExecutor.lastReachAbort = "-";
        kaptainwutax.tungsten.path.PathExecutor.breakOccluded = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakAimInTransit = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOccluderInPlan = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOccluderForeign = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakClearedOccluder = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOccluderProtected = 0;
        // ⛔ FOUND ORPHANED 2026-09-15: existed since the G28/G31 batch, never reset or read here.
        kaptainwutax.tungsten.path.PathExecutor.breakOccluderQueued = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakOccludedUnclearable = 0;
        kaptainwutax.tungsten.path.PathExecutor.ownCellPlaceAsPillar = 0;
        kaptainwutax.tungsten.path.PathExecutor.navResumeSkipped = 0;
        kaptainwutax.tungsten.path.PathExecutor.breakBudgetSized = 0;
        kaptainwutax.tungsten.path.PathExecutor.lastBreakMiss = "-";
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTripBlocked = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderKeysKept = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTungPicked = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTargetUnstandable = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderSpiralHeld = 0;
        adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTungDriven = 0;
        kaptainwutax.tungsten.path.PathFinder.emptyPathRefused = 0;
        kaptainwutax.tungsten.path.PathFinder.guideVanished = 0;
        kaptainwutax.tungsten.path.PathFinder.guideVanishedSalvaged = 0;
        kaptainwutax.tungsten.path.PathFinder.searchAborted = 0;
        kaptainwutax.tungsten.path.PathFinder.emitCount = 0;
        kaptainwutax.tungsten.path.PathFinder.emitTotalNodes = 0;
        kaptainwutax.tungsten.path.PathFinder.emitFresh = 0;
        kaptainwutax.tungsten.path.PathFinder.emitAppended = 0;
        kaptainwutax.tungsten.path.PathFinder.tryEmitCalls = 0;
        kaptainwutax.tungsten.path.PathFinder.tryEmitStationary = 0;
        kaptainwutax.tungsten.path.PathFinder.tryEmitMoving = 0;
        kaptainwutax.tungsten.path.PathFinder.goalTests = 0;
        kaptainwutax.tungsten.path.PathFinder.nearestApproachCm = 0;
        kaptainwutax.tungsten.path.PathFinder.lastGoalPair = "-";
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapAsked = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapMoved = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapFailed = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapToSelf = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.arrivedAtSnap = 0;
        kaptainwutax.tungsten.path.PathFinder.guideInfo = "-";
        kaptainwutax.tungsten.path.PathFinder.guideIdxReached = 0;
        kaptainwutax.tungsten.path.PathFinder.relaxedGuideDropped = 0;
        kaptainwutax.tungsten.path.PathFinder.gvpSamples = 0;
        kaptainwutax.tungsten.path.PathFinder.gvpTinyGuide = 0;
        kaptainwutax.tungsten.path.PathFinder.gvpStuckAtStart = 0;
        kaptainwutax.tungsten.path.PathFinder.gvpReachedGuideEnd = 0;
        kaptainwutax.tungsten.path.PathFinder.gvpNoGuide = 0;
        kaptainwutax.tungsten.path.PathFinder.guideFromFast = 0;
        kaptainwutax.tungsten.path.PathFinder.guideFromFastNowhere = 0;
        kaptainwutax.tungsten.path.PathFinder.guideFromCoarse = 0;
        kaptainwutax.tungsten.path.PathFinder.guideFromCoarseNowhere = 0;
        kaptainwutax.tungsten.path.PathFinder.truncCut = 0;
        kaptainwutax.tungsten.path.PathFinder.truncCutToOneNode = 0;
        kaptainwutax.tungsten.path.PathFinder.fastNowhereTruncated = 0;
        kaptainwutax.tungsten.path.PathFinder.fastNowhereOther = 0;
        kaptainwutax.tungsten.path.PathFinder.clearCoarseNowhere();
        kaptainwutax.tungsten.path.PathFinder.gvpHopShapes.clear();
        kaptainwutax.tungsten.path.PathFinder.gvpClearDumps();
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.fallCheckRun = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.fallCheckRefused = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smartKept = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smartDropped = 0;
        kaptainwutax.tungsten.path.PathFinder.resumeLetItFinish = 0;
        kaptainwutax.tungsten.path.PathFinder.stopBy.clear();
        kaptainwutax.tungsten.path.PathFinder.stallSpared = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsComplete = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsTimeout = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStopped = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsExhausted = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsClosestCm = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsFindCalls = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsSearchCalls = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsLoopIters = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStub = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStubHadCloser = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStubCloserCm = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsClosestUsed = 0;
        kaptainwutax.tungsten.path.PathFinder.salvageEmit = 0;
        kaptainwutax.tungsten.path.PathFinder.salvageEmitNodes = 0;
        kaptainwutax.tungsten.path.PathFinder.resetEmit = 0;
        kaptainwutax.tungsten.path.PathFinder.resetEmitNodes = 0;
        kaptainwutax.tungsten.path.PathFinder.resetEmitRefused = 0;
        kaptainwutax.tungsten.path.PathFinder.resetNoGain = 0;
        kaptainwutax.tungsten.path.PathFinder.rawChildren = 0;
        kaptainwutax.tungsten.path.PathFinder.validAfterFilter = 0;
        kaptainwutax.tungsten.path.PathFinder.expandedChildren = 0;
        kaptainwutax.tungsten.path.Node.rejJumpSneak = 0;
        kaptainwutax.tungsten.path.Node.rejAtWaypoint = 0;
        kaptainwutax.tungsten.path.Node.rejSneakAir = 0;
        kaptainwutax.tungsten.path.Node.rejSneakJump = 0;
        kaptainwutax.tungsten.path.Node.paramsOffered = 0;
        kaptainwutax.tungsten.path.Node.createCalls = 0;
        kaptainwutax.tungsten.path.Node.sweepKept = 0;
        kaptainwutax.tungsten.path.Node.sweepNarrowed = 0;
        kaptainwutax.tungsten.path.PathFinder.salvageEmit = 0;
        kaptainwutax.tungsten.path.PathFinder.salvageEmitNodes = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbResetDenied = 0;
        adris.altoclef.util.progresscheck.MovementProgressChecker.airProgressDenied = 0;
        adris.altoclef.chains.WorldSurvivalChain.lavaEscapeTicks = 0;
        adris.altoclef.chains.WorldSurvivalChain.lavaCondHazard = 0;
        adris.altoclef.chains.WorldSurvivalChain.lavaCondAllowed = 0;
        adris.altoclef.chains.WorldSurvivalChain.survivalEntered = 0;
        adris.altoclef.chains.WorldSurvivalChain.survivalPastGuard = 0;
        adris.altoclef.tasks.container.CraftInTableTask.tblAsked = 0;
        adris.altoclef.tasks.container.CraftInTableTask.tblFound = 0;
        adris.altoclef.tasks.container.CraftInTableTask.tblLastDist = 0;
        adris.altoclef.tasks.container.CraftInTableTask.tblLocal = 0;
        adris.altoclef.trackers.BlockScanner.scanStarted = 0;
        adris.altoclef.trackers.BlockScanner.scanDone = 0;
        adris.altoclef.tasks.CraftGenericManuallyTask.mcInvalidSlot = 0;
        adris.altoclef.control.Nav.navUnsafeAir = 0;
        adris.altoclef.control.SlotHandler.clickTrace = 0;
        adris.altoclef.tasks.container.DoStuffInContainerTask.dsicTrace = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smSelected = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smMoves = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.SmartMoves.waterMoves = 0;
        kaptainwutax.tungsten.path.PathFinder.physicsRanOut = 0;
        kaptainwutax.tungsten.path.PathFinder.fallGuardRetries = 0;
        kaptainwutax.tungsten.path.Node.fallHarmlessAllowed = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.blockFallHarmless = 0;
        kaptainwutax.tungsten.path.Node.fallPriced = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.blockFallPriced = 0;
        kaptainwutax.tungsten.path.PathFinder.gaveUpFallRetry = 0;
        kaptainwutax.tungsten.path.PathFinder.wallSkipRefused = 0;
        kaptainwutax.tungsten.path.PathFinder.wallAlreadyAir = 0;
        kaptainwutax.tungsten.path.PathExecutor.gotoResumedFromSearch = 0;
        kaptainwutax.tungsten.path.Node.fallMovesRejected = 0;
        kaptainwutax.tungsten.path.PathFinder.physicsRanOutSalvaged = 0;
        kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.blockRanOut = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropAsked = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanAccepted = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanUnreachable = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanNoBreak = 0;
        // Mechanism gates for mineStayOnSurface / mineAvoidUnderfoot. Declaring a gate and then
        // not exposing it is what made a 40-launch series void earlier today; wired with the flag
        // this time, and checked in a smoke test before any series was spent on it.
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanBelowFeet = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanUnderfoot = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanEnclosed = 0;
        adris.altoclef.control.Nav.navStopped = 0;
        adris.altoclef.control.Nav.navStoppedLive = 0;
        adris.altoclef.control.Nav.navSearchOnly = 0;
        adris.altoclef.util.goals.AltoGoal.FLEE_RELOCATED.set(0);
        adris.altoclef.util.goals.AltoGoal.FLEE_NO_SPOT.set(0);
        adris.altoclef.util.helpers.TungstenHelper.lockBarren = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockDroppedIdle = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockProductive = 0;
        adris.altoclef.util.helpers.TungstenHelper.findRefused = 0;
        // AND THE GEOMETRY WITH THEM. Its first run reported two barren locks on a PASSING course
        // whose lockBarren read 0 -- the entries were the previous run's, carried over because the
        // deque was not in this reset. A recording that survives the run it describes is the same
        // lying instrument as a counter that never zeroes, and this file has paid for that before.
        adris.altoclef.util.helpers.TungstenHelper.clearBarrenGeometry();
        adris.altoclef.util.helpers.TungstenHelper.lockTicks = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockSearching = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockExecuting = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockWalking = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockQueue = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockIdle = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockMoved = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockRetargetDone = 0;
        adris.altoclef.util.helpers.TungstenHelper.lockRetargetSkipped = 0;
        adris.altoclef.util.helpers.WorldHelper.BreakStats.cbHardness = 0;
        adris.altoclef.util.helpers.WorldHelper.BreakStats.cbAvoid = 0;
        adris.altoclef.util.helpers.WorldHelper.BreakStats.cbPlausible = 0;
        adris.altoclef.util.helpers.WorldHelper.BreakStats.cbReach = 0;
        adris.altoclef.settings.AltoClefSettings.avoidHitSet = 0;
        adris.altoclef.settings.AltoClefSettings.avoidHitPred = 0;
        adris.altoclef.BotBehaviour.breakAvoidersRegistered = 0;
        adris.altoclef.BotBehaviour.lastBreakAvoiderBy = "-";
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropSeen = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropNearExempt = 0;
        adris.altoclef.trackers.EntityTracker.etItemsSeen = 0;
        adris.altoclef.trackers.EntityTracker.etItemsGrounded = 0;
        adris.altoclef.trackers.EntityTracker.idAsked = 0;
        adris.altoclef.trackers.EntityTracker.idNoneTracked = 0;
        adris.altoclef.trackers.EntityTracker.idBlacklisted = 0;
        adris.altoclef.trackers.EntityTracker.idReturned = 0;
        adris.altoclef.tasks.ResourceTask.rtReached = 0;
        adris.altoclef.tasks.ResourceTask.rtAvoided = 0;
        adris.altoclef.tasks.ResourceTask.rtDropped = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalk = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkAbove = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkOnTop = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBeside = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow1 = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow2 = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow3 = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkDeepDeclined = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkLeaseCleared = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkSneakReleased = 0;
        // ⛔ FIVE COUNTERS ADDED TODAY AND NOT RESET, WHICH IS THE DEFECT TODAY WAS SPENT ON.
        // gamer_smoke was found calling a reset that zeroed nothing, and resetRunCounters was
        // found missing ten queue counters; both were fixed hours ago, and then five new counters
        // went in without one. It showed immediately: entBudget read 2 in BOTH arms of a paired
        // A/B, including the control where the branch cannot fire.
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.entityBudgetSpent = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBudgetSpent = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBlockGoal = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBuildHeld = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.dropFailRetargeted = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnBuild = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearBuild = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapRefusedSelf = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnAdopted = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnStale = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdRouteStopped = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcIdleRearmed = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigArmed = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigHeld = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigOnTop = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.walkerHeldAboveWp = 0;
        kaptainwutax.tungsten.task.FastNavigator.navStartFromSupport = 0;
        kaptainwutax.tungsten.task.FastNavigator.navCeilingMined = 0;
        kaptainwutax.tungsten.task.FastNavigator.navCeilingRefused = 0;
        kaptainwutax.tungsten.task.FastNavigator.navBudgetBoosted = 0;
        kaptainwutax.tungsten.task.FastNavigator.navStallReplans = 0;
        kaptainwutax.tungsten.task.FastNavigator.navStallGaveUp = 0;
        kaptainwutax.tungsten.task.FastNavigator.navBreakStarted = 0;
        kaptainwutax.tungsten.task.FastNavigator.navBreakTooFar = 0;
        kaptainwutax.tungsten.task.FastNavigator.navBreakResumed = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPillarRuns = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarCenterTimeout = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarNoHeadroom = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPillarSteered = 0;
        kaptainwutax.tungsten.task.FastNavigator.navHandoffSettled = 0;
        kaptainwutax.tungsten.task.FastNavigator.navHandoffSettleTimeout = 0;
        kaptainwutax.tungsten.path.PathFinder.pfRootMoving = 0;
        kaptainwutax.tungsten.task.FastNavigator.navTowerAllowedFarGoal = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPartialBuildWalked = 0;
        adris.altoclef.chains.MobDefenseChain.mdCreeperAvoid = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planPartialByCoef = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartSnapRefusedOnGround = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityLongHaul = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkImmediate = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaClosedInBand = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobTicks = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobClosing = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobSwings = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobHandoff = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobYielded = 0;
        kaptainwutax.tungsten.helpers.BlockPlaceHelper.throwawayRestocked = 0;
        kaptainwutax.tungsten.helpers.BlockPlaceHelper.throwawayRefused = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarColumnRefused = 0;
        kaptainwutax.tungsten.task.FastNavigator.navTowerRefusedBelow = 0;
        adris.altoclef.trackers.BlockScanner.scanCoolOffLifted = 0;
        adris.altoclef.trackers.EntityTracker.entityCoolOffLifted = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcBanLifted = 0;
        adris.altoclef.trackers.blacklisting.AbstractObjectBlacklist.blacklistExpired = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbLidDug = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbLidNoReach = 0;
        kaptainwutax.tungsten.path.movements.MovementSwim.swimLevelAimTicks = 0;
        kaptainwutax.tungsten.task.FastNavigator.navWetLegQueued = 0;
        kaptainwutax.tungsten.task.FastNavigator.navWetLegRefused = 0;
        kaptainwutax.tungsten.task.BlockPathWalker.walkerIntoHole = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarVineTicks = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarVineMet = 0;
        kaptainwutax.tungsten.path.PlaceRules.placeRefusedRecently = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPhysicsFailed = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPhysicsGaveUp = 0;
        kaptainwutax.tungsten.path.PathFinder.physicsBudgetOut = 0;
        kaptainwutax.tungsten.path.PathFinder.physicsBudgetOutSalvaged = 0;
        kaptainwutax.tungsten.task.FastNavigator.navArrivalRefusedByGoal = 0;
        adris.altoclef.chains.MobDefenseChain.mdCreeperUnseenNear = 0;
        adris.altoclef.chains.PlayerInteractionFixChain.fixToolSwaps = 0;
        adris.altoclef.control.KillAura.kaAuraOutOfReach = 0;
        adris.altoclef.control.KillAura.kaAuraEquip = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropDeepRepriced = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdRouteRefused = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planCreeperRefused = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planCreeperPriced = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbToolEquipped = 0;
        adris.altoclef.tasks.construction.DestroyBlockTask.dbAimWait = 0;
        kaptainwutax.tungsten.helpers.BlockBreakHelper.screenReleases = 0;
        kaptainwutax.tungsten.task.FastNavigator.navFeetCleared = 0;
        kaptainwutax.tungsten.task.FastNavigator.navFeetRefused = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarThinFeet = 0;
        kaptainwutax.tungsten.task.PillarTask.pillarNoRung = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planPillarInsideRefused = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planPillarFeetCleared = 0;
        adris.altoclef.tasks.InteractWithBlockTask.iwStallFailed = 0;
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdGoalLeft = 0;
        adris.altoclef.tasks.movement.GetToDropTask.dropMoved = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.puWoodFirst = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.puFeedsSkipped = 0;
        adris.altoclef.control.SlotHandler.shBanDropped = 0;
        adris.altoclef.control.SlotHandler.shBanDecayed = 0;
        adris.altoclef.control.SlotHandler.shBanClearedOnRespawn = 0;
        adris.altoclef.control.SlotHandler.shBanUnattributed = 0;
        kaptainwutax.tungsten.task.FastNavigator.navPartialWalked = 0;
        kaptainwutax.tungsten.task.FastNavigator.navNoPartialBelow = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.pursuitRestarts = 0;
        adris.altoclef.control.SlotHandler.shCallers.clear();
        adris.altoclef.control.SlotHandler.shRefreshes = 0;
        adris.altoclef.control.SlotHandler.shRefreshWithCursor = 0;
        adris.altoclef.tasks.InteractWithBlockTask.iwCantReach = 0;
        adris.altoclef.tasks.InteractWithBlockTask.iwWaiting = 0;
        adris.altoclef.tasks.InteractWithBlockTask.iwClicked = 0;
        adris.altoclef.tasks.InteractWithBlockTask.iwWanderFallback = 0;
        kaptainwutax.tungsten.task.FastNavigator.navShortRes = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.cpCalls = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.cpExhausted = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.cpStub = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.cpCells = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.cpDistinct = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalDropped = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalExpanded = 0;
        kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalUnturnable = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planCalls = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planLastExpanded = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planLastMs = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planLastSize = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planZeroExpand = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planExpand0 = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planExpand1 = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartRescued = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartSnapped = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartNoSupport = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartSupportedNoKids = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planStartIsGoal = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planAtGoalExact = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.planAtGoalYTol = 0;
        kaptainwutax.tungsten.path.fast.FastPlanner.clearAtGoalWho();
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.clearSnapToSelfWho();
        kaptainwutax.tungsten.task.FastNavigator.navEmptyRes = 0;
        kaptainwutax.tungsten.task.FastNavigator.navIncomplete = 0;
        kaptainwutax.tungsten.task.FastNavigator.navDeadEnd = 0;
        kaptainwutax.tungsten.task.FastNavigator.navOkRes = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbTicks = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbNoLook = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbRefused = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbOk = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbWander = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbProgFail = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbLocate = 0;
        adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbNoSpot = 0;
        adris.altoclef.tasks.slot.MoveItemToSlotTask.mvTicks = 0;
        adris.altoclef.tasks.slot.MoveItemToSlotTask.mvBlocked = 0;
        adris.altoclef.tasks.slot.MoveItemToSlotTask.mvPickup = 0;
        adris.altoclef.tasks.slot.MoveItemToSlotTask.mvPlace = 0;
        adris.altoclef.tasks.slot.MoveItemToSlotTask.mvNoSource = 0;
        adris.altoclef.tasks.movement.PickupDroppedItemTask.pursuitMaxSec = 0;
        adris.altoclef.trackers.EntityTracker.idDeepPicks = 0;
        adris.altoclef.trackers.EntityTracker.idDeepBeatOthers = 0;
        adris.altoclef.trackers.EntityTracker.idDropPick = "-";
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkAimClaimed = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkJumped = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.clearBlockedScenes();
        kaptainwutax.tungsten.path.movements.MovementQueue.clearNoClassShapes();
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkFwdKept = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkFwdLost = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.closeWalkKeysKept = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkMoved = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkCloser = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkAimed = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkLeased = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkYawKept = 0;
        adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkRetarget = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.edgeTraverse = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.edgeAscend = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.edgeDescend = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.edgeDiagonal = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.edgeOther = 0;
        kaptainwutax.tungsten.path.movements.Movement.placeRequested = 0;
        kaptainwutax.tungsten.path.movements.Movement.placeOnCooldown = 0;
        kaptainwutax.tungsten.path.movements.Movement.placeNoHit = 0;
        kaptainwutax.tungsten.path.movements.Movement.placeClicked = 0;
        // The PathExecutor place block was NEVER reset -- these were client-lifetime totals,
        // which is why captures read called=2579 and grew across a sweep. Per-run now, so the
        // inRange-to-clicked ratio means something within one run.
        kaptainwutax.tungsten.path.PathExecutor.placeCalled = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeDeferred = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeInRange = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeClicked = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeNoSupport = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeDeniedPolicy = 0;
        kaptainwutax.tungsten.path.PathExecutor.placeDeniedShape = 0;
        kaptainwutax.tungsten.path.movements.Movement.motionSteered = 0;
        kaptainwutax.tungsten.path.movements.Movement.sprintTicks = 0;
        kaptainwutax.tungsten.path.movements.Movement.moveTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.lowHpTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.lowHpDeclined = 0;
        kaptainwutax.tungsten.combat.CombatController.aimYieldedToBow = 0;
        kaptainwutax.tungsten.combat.CombatController.standOffDeclined = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaTungstenTicks = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaTaskTicks = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaCanHitTicks = 0;
        adris.altoclef.tasks.entity.AbstractKillEntityTask.kaEquipTicks = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteGate = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteInRange = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteHungry = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteFalling = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteMlg = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteUnsafe = 0;
        adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteItemNearNotHittable = 0;
        adris.altoclef.chains.MobDefenseChain.mdTungstenTicks = 0;
        adris.altoclef.chains.MobDefenseChain.mdFleeStuck = 0;
        adris.altoclef.chains.MobDefenseChain.mdFinishContact = 0;
        adris.altoclef.tasks.movement.CombatShelterTask.started = 0;
        adris.altoclef.tasks.movement.CombatShelterTask.sealedCount = 0;
        adris.altoclef.tasks.movement.CombatShelterTask.gaveUp = 0;
        adris.altoclef.tasks.entity.TunnelStandTask.started = 0;
        adris.altoclef.tasks.entity.TunnelStandTask.reached = 0;
        adris.altoclef.tasks.entity.TunnelStandTask.clearedCount = 0;
        adris.altoclef.tasks.entity.TunnelStandTask.unusedCount = 0;
        adris.altoclef.chains.MobDefenseChain.mdFleeShooter = 0;
        adris.altoclef.chains.MobDefenseChain.mdFarTicks = 0;
        adris.altoclef.chains.MobDefenseChain.mdFarGapMilli = 0;
        adris.altoclef.chains.MobDefenseChain.mdArrows = 0;
        adris.altoclef.chains.MobDefenseChain.mdArrowGapMilli = 0;
        adris.altoclef.chains.MobDefenseChain.mdArrowGapMaxMilli = 0;
        adris.altoclef.chains.MobDefenseChain.seenArrowIds.clear();
        adris.altoclef.chains.MobDefenseChain.mdDraws = 0;
        adris.altoclef.chains.MobDefenseChain.mdDrawTicks = 0;
        adris.altoclef.chains.MobDefenseChain.mdDrawMaxTicks = 0;
        adris.altoclef.chains.MobDefenseChain.mdDrawGapMilli = 0;
        adris.altoclef.chains.MobDefenseChain.mdBandTicks = 0;
        // -1, NOT 0. Zero is a real and interesting value here -- "our first swing passed on
        // the very tick the band was entered" -- so it cannot double as "never happened".
        adris.altoclef.chains.MobDefenseChain.mdBandToFirstSwing = -1;
        adris.altoclef.chains.MobDefenseChain.mdDodgeYielded = 0;
        kaptainwutax.tungsten.combat.ApproachLatch.reset();
        // THE SIXTH DEAD INSTRUMENT TODAY. These two count the "block failed to break ->
        // ban a radius-50 cube" decision that empties the minable-block list, and nothing has
        // ever read them. mine_stone scores 1 of 6 with the ban visible in the client log.
        adris.altoclef.chains.WorldSurvivalChain.breakFailClaimed = 0;
        adris.altoclef.chains.WorldSurvivalChain.breakFailOutOfReach = 0;
        adris.altoclef.chains.WorldSurvivalChain.breakFailBuried = 0;
        adris.altoclef.chains.WorldSurvivalChain.breakBanWide = 0;
        adris.altoclef.chains.WorldSurvivalChain.breakFailRetried = 0;
        // DECLARED AS A MECHANISM GATE AND THEN NOT EXPOSED -- which made the series that
        // depended on it VOID by its own rule. Seventh dead instrument found today and the only
        // one I created, in the same change as the gate that needed it.
        adris.altoclef.chains.UnstuckChain.strandedRescues = 0;
        adris.altoclef.chains.UnstuckChain.rescueNearPrevious = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcReofferedBanned = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcRefusedBanned = 0;
        adris.altoclef.util.helpers.TungstenHelper.tpNotLoaded = 0;
        adris.altoclef.util.helpers.TungstenHelper.tpFailCount = 0;
        adris.altoclef.util.helpers.TungstenHelper.tpBarren = 0;
        adris.altoclef.util.helpers.TungstenHelper.tpCooldown = 0;
        adris.altoclef.util.helpers.TungstenHelper.tpBarrenBypassed = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickFar = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickTotal = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickFarthest = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickCalls = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickDrop = 0;
        adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcPursuitFarthest = 0;
        adris.altoclef.chains.UnstuckChain.rescueMovedOn = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.mineRetarget = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.mineRetargetCm = 0;
        adris.altoclef.tasks.resources.MineAndCollectTask.mineRetargetBack = 0;
        adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask.thrownByType.clear();
        adris.altoclef.tasksystem.TaskRunner.chainTicks.clear();
        adris.altoclef.chains.UnstuckChain.strandedSkippedDigging = 0;
        adris.altoclef.chains.UnstuckChain.unstuckOwnedTicks = 0;
        adris.altoclef.chains.UnstuckChain.unstuckAcrobaticsSuppressed = 0;
        adris.altoclef.chains.UnstuckChain.gpAppended = 0;
        adris.altoclef.chains.UnstuckChain.gpNotInGame = 0;
        adris.altoclef.chains.UnstuckChain.gpPaused = 0;
        adris.altoclef.chains.UnstuckChain.gpNoUserTask = 0;
        adris.altoclef.chains.UnstuckChain.gpContainer = 0;
        adris.altoclef.chains.MobDefenseChain.mdDodgeTaskTicks = 0;
        adris.altoclef.chains.MobDefenseChain.mdDodgeTaskGapMilli = 0;
        adris.altoclef.chains.MobDefenseChain.resetDamageLedger();
        kaptainwutax.tungsten.combat.CombatController.strafeFarTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.strafeNearTicks = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.driveTicks = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.searches = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.searchDeviated = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.searchAllUnsafe = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.searchRejected = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.searchJumped = 0;
        kaptainwutax.tungsten.task.ProjectileDodge.unsafeDropped = 0;
        adris.altoclef.chains.MobDefenseChain.mdAuraTungstenTicks = 0;
        _mod.getMobDefenseChain().resetDamageCounters();
        kaptainwutax.tungsten.combat.DamageWatch.reset();
        adris.altoclef.chains.MobDefenseChain.mdPillarDefence = 0;
        adris.altoclef.chains.MobDefenseChain.mdBowTicks = 0;
        kaptainwutax.tungsten.task.BowShooter.resetShotsFired();
        kaptainwutax.tungsten.task.RunAwayTask.resetCounters();
        // The gate ACCUMULATORS need zeroing with everything else, and the instrument caught its
        // own omission the first time it ran: angleMean=258 with angleMax=172 is impossible, and
        // only a sum carried over from a previous run can produce it.
        kaptainwutax.tungsten.combat.TriggerBot.gMeleeWithBow = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gMeleeArmed = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gAngleSum = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gAngleMax = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReachDistSum = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReachDistMax = 0;
        kaptainwutax.tungsten.combat.CombatController.resetAimCounters();
        // The give-back counter must die with its run like every other. It did not, and the
        // control arm of its own A/B printed bowGaveBack=9 with the flag OFF -- the seventh
        // counter this session to outlive the thing it describes.
        kaptainwutax.tungsten.task.BowShooter.aimReleasedTooClose = 0;
        kaptainwutax.tungsten.task.BowShooter.declinedClosing = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qBurnedInPlace = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qTeleported = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.qStuckNoMove = 0;
        kaptainwutax.tungsten.path.movements.MovementQueue.clearStuckScenes();
        adris.altoclef.tasks.slot.EnsureFreeCursorSlotTask.cursorGaveUp = 0;
        // THE SWING GATES HAVE TO BE RESET TOO, OR THEY REPORT AN OLD FIGHT.
        // They were left out, so a mob-combat probe read total=161 passed=8 -- values left over
        // from a pvp suite hours earlier -- and they never moved, which was mistaken for "eight
        // swings that dealt no damage". The truth was that the trigger bot never ticked at all.
        // A counter that survives its run is a counter that lies about the next one.
        // THESE FIVE WERE NEVER RESET WHILE EVERYTHING AROUND THEM WAS, WHICH MAKES THEM TRAPS.
        // closeStats' counters accumulated for the LIFETIME of the container while gTotal beside
        // them cleared every run, so reading the two together invites a comparison that cannot be
        // true: "in reach 259 ticks but only 71 trigger evaluations" is a lifetime number set
        // against a per-run one. That exact reading was taken as evidence tonight that the OFFENCE
        // was broken, and it is not evidence of anything. Same window or no comparison.
        kaptainwutax.tungsten.combat.CombatController.inReachTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.nearReachTicks = 0;
        kaptainwutax.tungsten.combat.CombatController.fwdWanted = 0;
        kaptainwutax.tungsten.combat.CombatController.fwdAsked = 0;
        kaptainwutax.tungsten.combat.CombatController.fwdPressed = 0;
        // SEVEN, NOT FIVE. dirAsked/dirBlockedFwd answer "did the edge guard refuse the step
        // forward" -- the question directly beneath fwdWanted vs fwdAsked -- and they sat two lines
        // from this reset without being in it. Found while wiring closeStats into the mob courses,
        // which would have printed a container-lifetime total beside per-run counters and invited
        // the very comparison the paragraph above says cannot be true.
        kaptainwutax.tungsten.combat.CombatController.dirAsked = 0;
        kaptainwutax.tungsten.combat.CombatController.dirBlockedFwd = 0;
        kaptainwutax.tungsten.task.BowShooter.noSolution = 0;
        kaptainwutax.tungsten.task.BowShooter.restarts = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingChargeSum = 0;
        // OUTLIVED ITS RUN. Read 30 and 63 in CONTROL arms that sent nothing, because nothing
        // ever zeroed it; only the deltas between runs were honest. Same class of bug as the
        // one this counter was added to guard against.
        kaptainwutax.tungsten.combat.WeaponSelector.slotSyncSent = 0;
        kaptainwutax.tungsten.combat.WeaponSelector.slotReasserted = 0;
        kaptainwutax.tungsten.combat.WeaponSelector.strayAttackTicks = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingHeldForSwitch = 0;
        kaptainwutax.tungsten.combat.CombatController.lowHpByLosing = 0;
        kaptainwutax.tungsten.combat.CombatController.lowHpHeldWithBow = 0;
        kaptainwutax.tungsten.combat.WeaponSelector.strayAttackWithNonWeapon = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gCritSprintReleased = 0;
        kaptainwutax.tungsten.combat.DamageWatch.takeTiny = 0;
        kaptainwutax.tungsten.combat.DamageWatch.clearSmallHitCauses();
        kaptainwutax.tungsten.combat.DamageWatch.takePartial = 0;
        kaptainwutax.tungsten.combat.DamageWatch.takeFlat = 0;
        kaptainwutax.tungsten.combat.DamageWatch.takeBig = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingWeaponSum = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingNoWeapon = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingDeferred = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gSwingCritWindow = 0;
        kaptainwutax.tungsten.combat.TriggerBot.lifetimeCrits = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gTotal = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gClick = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gCooldown = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReach = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFar = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyNear = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFarDodging = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFarWalking = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFarFwdHeld = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFarSprintHeld = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gReadyFarStrafeHeld = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gNotReadyFar = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gNotReadyNear = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gAngle = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gLos = 0;
        kaptainwutax.tungsten.combat.TriggerBot.gPassed = 0;
        kaptainwutax.tungsten.path.PathFinder.staleRootRejections = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.planCalls = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.planUsable = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.planTooShort = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.physicsFallbacks = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.traversableCells = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.routeCells = 0;
        kaptainwutax.tungsten.task.FollowEntityTask.routeSamples = 0;
        kaptainwutax.tungsten.task.PunkPlayerTask.resetCounters();
        kaptainwutax.tungsten.helpers.BlockPlaceHelper.resetCounters();
        java.util.Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        return out;
    }

    /** Bridge execution telemetry: ticks the place logic ran, ticks deferred because the bot
     *  was still walking there, ticks actually in range, and blocks actually clicked. */
    /**
     * Ask the crafting-recipe tracker what it knows, and MAKE it answer.
     *
     * <h2>Why this exists as a lever rather than a counter</h2>
     *
     * Trackers rebuild lazily: {@code ensureUpdated()} runs only when one of their getters is
     * called. So a bare {@code recipesKnown} counter reads 0 in any course that never asks the
     * tracker anything -- which is every course on the flat arena -- and a reading that cannot
     * distinguish "the port is broken" from "nobody asked" is not a measurement at all.
     *
     * <p>This calls a getter, which forces the rebuild, and then reports. Deliberately probes a few
     * named items across both grid sizes: oak planks (2x2, one ingredient), a crafting table (2x2,
     * four), a stone pickaxe (3x3, mixed) and a bucket (3x3, the one BeatMinecraftTask asks the
     * tracker for by name).
     *
     * @return {@code recipesKnown=N oak_planks=true crafting_table=true stone_pickaxe=true bucket=true}
     */
    public String recipeProbe() {
        AltoClef mod = AltoClef.getInstance();
        if (mod == null || mod.getCraftingRecipeTracker() == null) {
            return "recipeProbe: no mod";
        }
        net.minecraft.item.Item[] probes = {
                net.minecraft.item.Items.OAK_PLANKS,
                net.minecraft.item.Items.CRAFTING_TABLE,
                net.minecraft.item.Items.STONE_PICKAXE,
                net.minecraft.item.Items.BUCKET,
        };
        StringBuilder out = new StringBuilder();
        for (net.minecraft.item.Item probe : probes) {
            // hasRecipeForItem calls ensureUpdated, which is the whole point of asking.
            boolean known = mod.getCraftingRecipeTracker().hasRecipeForItem(probe);
            out.append(' ').append(net.minecraft.registry.Registries.ITEM.getId(probe).getPath())
                    .append('=').append(known);
        }
        return "recipesKnown=" + adris.altoclef.trackers.CraftingRecipeTracker.recipesKnown + out;
    }

    public String placeStats() {
        // Two engines, both reported. The first four are the SPLIT path (walker moves the body,
        // PathExecutor.tickPlacing aims and clicks) whose seam measured clicked=0 across eleven
        // thousand in-range ticks. The `mq`/`mv` numbers are the ported baritone MovementQueue that
        // replaces it for bridge legs: mq* is the chain (legs started, steps completed, handbacks,
        // timeouts, ticks owned), mv* is the one and only promotion to a click — a movement asked for
        // CLICK_RIGHT because its live crosshair agreed, and interactBlock said SUCCESS.
        return "roofTargets=" + adris.altoclef.tasks.entity.EndermanShelterTask.roofTargetCount()
                + " pillarTargets=" + adris.altoclef.tasks.entity.EndermanShelterTask.pillarTargetCount()
                + " " + String.format(
                "called=%d deferred=%d inRange=%d clicked=%d noSup=%d/%d/%d"
                        + " | mqStarted=%d mqSteps=%d mqBack=%d mqTimeout=%d mqTicks=%d step=%d/%d"
                        + " pdEnter=%d pdNotPrim=%d pdPillar=%d pdBridge=%d pdStuck=%d pdWalking=%d pdNear=%d pdNoGoal=%d pdFinished=%d pdNoVec=%d pdStallWalk=%d pdStallReset=%d pdQueueShort=%d pdNearBusy=%d pdNearFind=%d pdPlan=%d/%d/%d pdLegacy=%d pdLegacyTung=%d/%d exArrived=%d exRanOut=%d exSprint=%d/%d execYieldMiner=%d execDigYieldMiner=%d oreSeen=%d/%d/%d sleepDeclined=%d oreNear=%.1f/%.1f nearLockDropped=%d unknownGoal=%s dbTick=%d dbUnreachMove=%d dbUnreachWater=%d dbUnreachPillager=%d dbNear=%d dbFar=%d dbDistSum=%d dbNearTick=%d noReach=%d air=%d hungry=%d unsafe=%d blockedBy=%s dbTargetAir=%d rayLeaves=%d rayOther=%d rayMiss=%d leafCleared=%d dbBlocked=%d/%d/%d dbNoRetreat=%d dbStepOver=%d dbApproachStall=%d dbBestDist=%d dbTargets=%d/%d dbReachGoal=%d dbBuilderYield=%d dbBuildHeldStuck=%d iw=%d/%d/%d/%d cgTick=%d cgBig=%d cgInv=%d cgNoScreen=%d cgSent=%d cgOutReady=%d cgLastSent=%s cgCraftable=%d cgNotCraftable=%d cgBookOk=%d cgBookNone=%d cgSmall=%d cgScreen=%s ciTick=%d ciCollect=%d ciReceive=%d ciGrid=%d mdCalls=%d mdWon=%d mdFlee=%d mdFight=%d mdRet=%d/%d/%d/%d/%d/%d/%d/%d/%d/%d vgCalls=%d vgEdge=%d vgFall=%d/%d/%d/%d rimBack=%d kbThrow=%d/%d/%d/%d kbImp=%d/%d/%d shIssued=%d shDropped=%d shBlack=%d shThrown=%d shKept=%d shRefresh=%d/%d shWho=[%s] fixKept=%d thrown=[%s] throwers=[%s] dropPick=[%s] deepPicks=%d/%d dropBudget=%d dropBlock=%d/%d/%d pdFnBuild=%d pdNearBuild=%d snapSelfRefused=%d pdFnOrphan=%d/%d pdRouteStopped=%d dcIdleRearm=%d pdDig=%d/%d/%d walkerHeldAbove=%d navStartSupport=%d navCeiling=%d/%d navBudgetBoost=%d navStall=%d/%d navBreak=%d/%d/%d navPillarRuns=%d pillarCenterTimeout=%d pillarNoHeadroom=%d navPillarSteered=%d navHandoffRest=%d/%d pfRootMoving=%d navTowerAllowedFar=%d navPartialBuild=%d mdCreeperAvoid=%d planPartialCoef=%d startSnapRefused=%d entLongHaul=%d/%d kaClose=%d kaMob=%d/%d/%d/%d/%d scaffold=%d/%d pillarColRefused=%d navTowerBelow=%d banLifted=%d/%d/%d banExpired=%d dbLid=%d/%d swimAim=%d navWet=%d/%d intoHole=%d pillarVine=%d/%d placeRefused=%d navPhysics=%d/%d physicsBudgetOut=%d/%d navArrivalRefused=%d mdCreeperUnseen=%d fixToolSwaps=%d kaAura=%d/%d dropDeep=%d pdRouteRefused=%d planCreeper=%d/%d dbToolEquipped=%d dbAimWait=%d dbScreenRelease=%d navFeet=%d/%d pillarThin=%d/%d planPillarIn=%d/%d iwStall=%d goalLeft=%d/%d puPick=%d/%d navPartial=%d/%d pursuit=%d/%ds entBudget=%d gmDisc=%d gmRecSet=%d gmGuard=%d gmConn=%d shLastBlackSlot=%d slotYeet=%d shBan=%d/%d/%d/%d@%d"
                        + " mqLost=%d mqStatusFail=%d mqRefused=%d(short=%d vetoed=%d) mqNoClass=%d mqNullEdge=%d mqExpand=%d/%d/%d/%d mqExpandAt=%s qRebased=%d qOffRoute=%d qUnreachReplan=%d gridCorner=%d dbFarRetry=%d/%d plan=%d/%d/%dms/sz%d/zero%d(e0=%d,e1=%d,resc=%d,snap=%d,noSup=%d,supNoKids=%d,atGoal=%d(ex%d,ytol%d)@%s) cp=%d/%d/%d/%d/%d diag=%d/%d/%d navRes=%d/%d/%d/%d/%d navBridgeRescued=%d walkerHoleHeld=%d dirHzd=%d walkLava=%d hzRefuse=%d/%d/%d chk%d vgYieldRoute=%d lavaMargin=%d/%d cliff=%d underfoot=%d noSprintOver=%d breakByLava=%d diagonalWalled=%d staleTail=%d ungagged=%d walkYield=%d walkYieldMiner=%d walkMode=%d/%d/%d mqParkour=%d mqAdmitMismatch=%d qPrep=%d/%d blindPrep=%d mqNull=%d gaveUp=%d/%d mineRe=%d@%dcm/back%d dc=%d/%d/%d/%d/%d/none%d/same%d/gave%d/rst%d@%dcm/mv%d-%d/idle%d/still%d-%d mc=%d/%d/%d/%d/%d mcFlight=%d mcSwitch=%d toolSwap=%d recipesKnown=%d wander=%d wanderMoved=%d wanderChk=%d/%d wanderFail=%d wanderDenied=%d/%d wanderTung=%d/%d/u%d wanderTargetUnstandable=%d wanderSpiralHeld=%d stallWhy=%d/%d/%d/%d/%d stallExec=%d/%d/%d/%d/%d stallExecWork=%d/%d stallMiner=%d/%d stallPlacingOnly=%d mine=%d/%d attackThief=[%s] fireReleaseSkipped=%d breakAim=%d/%d/%d/%d breakAbort=%d/%d breakReach=%d/%d/%d reachAt=%s breakMissWhy=%d/%d breakOccluder=%d/%d breakClearWay=%d/%d breakMiss=%s wanderTripBlocked=%d emptyPathRefused=%d guideVanished=%d/%d searchAborted=%d emit=%d/%d/%d/%d tryEmit=%d/%d/mv%d goal=%d/%d/%s snap=%d/%d/%d/self%d[%s] arrivedAtSnap=%d guide=%s/idx%d/relaxDrop%d gvp=%d/tiny%d/start%d/end%d/noGuide%d guideSrc=%d/%d/%d/%d trunc=%d/%d fastNowhere=%d/%d coarseNowhereBy[%s] gvpHop[%s]/fallChk%d-%d/smart%d-%d/resumeKept%d/stopBy[%s]/spared%d/bsEnd[c%d t%d s%d x%d]closest%dcm bsIn[f%d s%d i%d] bsStub=%d/%d@%dcm bsClosestUsed=%d salvage=%d/%d resetEmit=%d/%d resetRefused=%d resetNoGain=%d children=%d/%d/%d rej=%d/%d/%d/%d gen=%d/%d sweepKept=%d/%d salvageEmit=%d/%d dbDenied=%d airProg=%d lavaEsc=%d lavaCond=%d/%d surv=%d/%d tbl=%d/%d@%d tblLocal=%d bs=%d/%d/%d/%d@%dms navUnsafeAir=%d sm=%d/%d smWater=%d srch=%d/%d/%d fallRetry=%d/%d fallHarmless=%d/%d fallPriced=%d/%d gaveUpFallRetry=%d wallSkipRefused=%d wallAlreadyAir=%d gotoResumedFromSearch=%d drop=%d/%d/%d scan=%d/%d/%d/%d/%d/%d navStop=%d/%d/%d fleeSpot=%d/%d lock=%d/%d/%d@%s lockAnat=%d/%d/%d/%d/%d/%d/%d lockDroppedIdle=%d lockRetarget=%d/%d cb=%d/%d/%d/%d avoidSrc=%d/%d/%d/%d@%s/%s et=%d/%d"
                        + " sprint=%d/%d lowHp=%d/%d standOff=%d hurt=%d/%d/%d hurtWin=%d/%d diseng=%d/%d ctl=%d cq=%d/%d/%d los=%d/%d/%d/%d kaTung=%d/%d/%d/%d dte=%d/%d/%d/%d/%d/%d/near%d mdTung=%d/%d mdFleeStuck=%d mdFinish=%d cover=%d/%d/%d stand=%d/%d/%d/%d mdFleeShooter=%d mdFar=%d/%d arrows=%d/%.2f/%.2f draws=%d/%d/%d/%.2f band=%d/%d dodgeYield=%d latch=%d/%d breakFail=%d/%d/%d/%d/%d chains=[%s] stranded=%d/dig%d/own%d/back%d/away%d/%s/%s/acro%d banned=%d/%d tp=%d/%d/%d/%d/byp%d minePick=%d/%d/max%d/calls%d/drop%d dcFar=%d gp=%d/%d/%d/%d/%d dodgeTask=%d/%.2f dealt=%.1f/%.1f/%d hitSize=%d/%d/%d/%d takeSize=%d/%d/%d/%d slotSync=%d/%d critReset=%d stray=%d/%d heldSwing=%d loseKite=%d holdBow=%d punkKept=%d swingHits=%d dodgeDrive=%d hop=%d/%d/%d/%d/%d/%d/%d mdPillarD=%d dmgTaken=%.1f dw=%d/%.1f/%.2f/%.2f/%d/%d dwNoBlame=%d dmgWhy=%d/%d/%d/%d/%d@%.1f strafe=%d/%d voidEntries=%d voidTicks=%d lastFall=[%s] hits=%d/%d/%d/%d hitRange=%.2f/%.2f mdBow=%d bowShots=%d bowWild=%d bowNoSol=%d bowRestart=%d bowAimTO=%d bowDrawTO=%d bowBestMiss=%.2f bowFacing=%d bowNoRoom=%d flee=%d/%d/%d/%d/%d/%d qBurn=%d qTp=%d qNoMove=%d stuck=[%s] staleRoot=%d"
                        + " | mvRequested=%d mvCooldown=%d mvNoHit=%d mvClicked=%d mvSteered=%d"
                        + " | mv=%d/%d/%d/%d/%d pnb=%d/%d/%d/%d pnbExit=%d/%d/%d/%d gateThrough=%d gateHeld=%d queued=%d queuePlaced=%d"
                        + " entityReleased=%d/%d idrop=%d/%d/%d/%d rt=%d/%d/%d entityCloseWalk=%d/%d/%d/%d/%d/%d/%d closeWalkGeom=%d/%d/%d/%d deep=%d/%d/%d cwJump=%d cwSneakRel=%d cwLease=%d cwDeep=%d closeWalkFwd=%d/%d/%d"
                        // ⛔ FOUND ORPHANED 2026-09-15: these four counters (G28/G31) already existed in
                        // PathExecutor but were never wired into stats -- accumulating forever with no
                        // way to read or reset them via this py4j mechanism, unlike every sibling counter
                        // from the same batch. Appended at the tail so no existing %d position shifts.
                        + " breakOccluderQueued=%d breakOccludedUnclearable=%d ownCellPlaceAsPillar=%d navResumeSkipped=%d"
                        + " breakBudgetSized=%d",
                kaptainwutax.tungsten.path.PathExecutor.placeCalled,
                kaptainwutax.tungsten.path.PathExecutor.placeDeferred,
                kaptainwutax.tungsten.path.PathExecutor.placeInRange,
                kaptainwutax.tungsten.path.PathExecutor.placeClicked,
                kaptainwutax.tungsten.path.PathExecutor.placeNoSupport,
                kaptainwutax.tungsten.path.PathExecutor.placeDeniedPolicy,
                kaptainwutax.tungsten.path.PathExecutor.placeDeniedShape,
                kaptainwutax.tungsten.path.movements.MovementQueue.qStarted,
                kaptainwutax.tungsten.path.movements.MovementQueue.qSteps,
                kaptainwutax.tungsten.path.movements.MovementQueue.qUnreachable,
                kaptainwutax.tungsten.path.movements.MovementQueue.qTimeout,
                kaptainwutax.tungsten.path.movements.MovementQueue.qTicks,
                kaptainwutax.tungsten.path.movements.MovementQueue.getIndex(),
                kaptainwutax.tungsten.path.movements.MovementQueue.size(),
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdEnter,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNotPrimary,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPillar,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdBridge,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStuckGiveUp,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdWalking,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNear,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNoGoal,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFinished,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNoVec,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStallWalker,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdStallReset,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdQueueTooShort,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearBusy,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearFind,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanning,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanGiveUp,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdPlanNoReset,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyPath,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyToTungsten,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLegacyDeclined,
                kaptainwutax.tungsten.path.PathExecutor.execArrived,
                kaptainwutax.tungsten.path.PathExecutor.execRanOut,
                // sprinted / total executor ticks. The sprint is chosen by the PATH NODE
                // (SprintPolicy at move-generation time), not by the executor, so a flee that never
                // requests it walks the whole way and no amount of shooting discipline can matter.
                kaptainwutax.tungsten.path.PathExecutor.execSprintTicks,
                kaptainwutax.tungsten.path.PathExecutor.execTicks,
                kaptainwutax.tungsten.path.PathExecutor.execYieldMiner,
                kaptainwutax.tungsten.path.PathExecutor.execDigYieldMiner,
                adris.altoclef.control.Nav.oreCoalSeen,
                adris.altoclef.control.Nav.oreIronSeen,
                adris.altoclef.control.Nav.oreSample,
                adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask.sleepDeclined,
                adris.altoclef.control.Nav.oreCoalNearest,
                adris.altoclef.control.Nav.oreIronNearest,
                adris.altoclef.tasks.movement.GetToEntityTask.nearLockDropped,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdLastUnknownGoal,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbTick,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachMove,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachWater,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachPillager,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachNear,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachFar,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbUnreachDistSum,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNearTick,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNearNoReach,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNearAirborne,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNearHungry,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNearUnsafe,
                kaptainwutax.tungsten.path.movements.RotationHelper.blockedBy,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetAir,
                kaptainwutax.tungsten.path.movements.RotationHelper.rayLeaves,
                kaptainwutax.tungsten.path.movements.RotationHelper.rayOtherBlock,
                kaptainwutax.tungsten.path.movements.RotationHelper.rayMiss,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbLeafCleared,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedSelfFloor,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedUnclearable,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBlockedNoReach,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbNoRetreat,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbStepOver,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbApproachStalled,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBestDistTenths,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetsSeen,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbTargetsReached,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbReachGoal,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBuilderYield,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbBuildHeldStuck,
                adris.altoclef.tasks.InteractWithBlockTask.iwCantReach,
                adris.altoclef.tasks.InteractWithBlockTask.iwWaiting,
                adris.altoclef.tasks.InteractWithBlockTask.iwClicked,
                adris.altoclef.tasks.InteractWithBlockTask.iwWanderFallback,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgTick,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBigOpen,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgInvOpen,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgNoScreen,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgSent,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgOutputReady,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgLastSent,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgCraftable,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgNotCraftable,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBookCraftable,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgBookNone,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgTooSmallGrid,
                adris.altoclef.tasks.CraftGenericWithRecipeBooksTask.cgScreen,
                adris.altoclef.tasks.CraftInInventoryTask.ciTick,
                adris.altoclef.tasks.CraftInInventoryTask.ciCollect,
                adris.altoclef.tasks.CraftInInventoryTask.ciReceive,
                adris.altoclef.tasks.CraftInInventoryTask.ciGridStranded,
                adris.altoclef.chains.MobDefenseChain.mdPriorityCalls,
                adris.altoclef.chains.MobDefenseChain.mdWon,
                adris.altoclef.chains.MobDefenseChain.mdFlee,
                adris.altoclef.chains.MobDefenseChain.mdFight,
                adris.altoclef.chains.MobDefenseChain.mdRet0,
                adris.altoclef.chains.MobDefenseChain.mdRet1,
                adris.altoclef.chains.MobDefenseChain.mdRet2,
                adris.altoclef.chains.MobDefenseChain.mdRet3,
                adris.altoclef.chains.MobDefenseChain.mdRet4,
                adris.altoclef.chains.MobDefenseChain.mdRet5,
                adris.altoclef.chains.MobDefenseChain.mdRet6,
                adris.altoclef.chains.MobDefenseChain.mdRet7,
                adris.altoclef.chains.MobDefenseChain.mdRet8,
                adris.altoclef.chains.MobDefenseChain.mdRet9,
                kaptainwutax.tungsten.combat.VoidGuard.vgCalls,
                // ORDER MATTERS AND I GOT IT WRONG ONCE: vgEdge=%d comes SECOND in the format, so
                // vgEdgeSeen must be the second arg. Inserting the vgFall four ahead of it shifted
                // every value one place and printed afterEdge=117 against onset=5 -- impossible,
                // since both increment in the same branch. That impossibility is the only reason
                // the mis-order was caught rather than believed.
                kaptainwutax.tungsten.combat.VoidGuard.vgEdgeSeen,
                kaptainwutax.tungsten.combat.VoidGuard.vgFallOnset,
                kaptainwutax.tungsten.combat.VoidGuard.vgFallHurt,
                kaptainwutax.tungsten.combat.VoidGuard.vgFallSprint,
                kaptainwutax.tungsten.combat.VoidGuard.vgFallAfterEdge,
                kaptainwutax.tungsten.combat.CombatController.rimAtBackTicks,
                kaptainwutax.tungsten.combat.VoidGuard.kbThrowMax,
                kaptainwutax.tungsten.combat.VoidGuard.kbThrowSum,
                kaptainwutax.tungsten.combat.VoidGuard.kbThrowN,
                kaptainwutax.tungsten.combat.VoidGuard.kbThrowOverRadius,
                kaptainwutax.tungsten.combat.VoidGuard.kbImpulseMax,
                kaptainwutax.tungsten.combat.VoidGuard.kbImpulseSum,
                kaptainwutax.tungsten.combat.VoidGuard.kbImpulseN,
                adris.altoclef.control.SlotHandler.shIssued,
                adris.altoclef.control.SlotHandler.shDropped,
                adris.altoclef.control.SlotHandler.shBlacklisted,
                adris.altoclef.control.SlotHandler.shThrown,
                adris.altoclef.control.SlotHandler.shUnresolvedKept,
                adris.altoclef.control.SlotHandler.shRefreshes,
                adris.altoclef.control.SlotHandler.shRefreshWithCursor,
                adris.altoclef.control.SlotHandler.shCallersDump(),
                adris.altoclef.chains.PlayerInteractionFixChain.fixKeptCursor,
                adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask.thrownDump(),
                adris.altoclef.control.SlotHandler.throwers(),
                adris.altoclef.trackers.EntityTracker.idDropPick,
                adris.altoclef.trackers.EntityTracker.idDeepPicks,
                adris.altoclef.trackers.EntityTracker.idDeepBeatOthers,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBudgetSpent,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBlockGoal,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.dropBuildHeld,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.dropFailRetargeted,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnBuild,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdNearBuild,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapRefusedSelf,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnAdopted,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdFnStale,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdRouteStopped,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcIdleRearmed,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigArmed,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigHeld,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdDigOnTop,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerHeldAboveWp,
                kaptainwutax.tungsten.task.FastNavigator.navStartFromSupport,
                kaptainwutax.tungsten.task.FastNavigator.navCeilingMined,
                kaptainwutax.tungsten.task.FastNavigator.navCeilingRefused,
                kaptainwutax.tungsten.task.FastNavigator.navBudgetBoosted,
                kaptainwutax.tungsten.task.FastNavigator.navStallReplans,
                kaptainwutax.tungsten.task.FastNavigator.navStallGaveUp,
                kaptainwutax.tungsten.task.FastNavigator.navBreakStarted,
                kaptainwutax.tungsten.task.FastNavigator.navBreakTooFar,
                kaptainwutax.tungsten.task.FastNavigator.navBreakResumed,
                kaptainwutax.tungsten.task.FastNavigator.navPillarRuns,
                kaptainwutax.tungsten.task.PillarTask.pillarCenterTimeout,
                kaptainwutax.tungsten.task.PillarTask.pillarNoHeadroom,
                kaptainwutax.tungsten.task.FastNavigator.navPillarSteered,
                kaptainwutax.tungsten.task.FastNavigator.navHandoffSettled,
                kaptainwutax.tungsten.task.FastNavigator.navHandoffSettleTimeout,
                kaptainwutax.tungsten.path.PathFinder.pfRootMoving,
                kaptainwutax.tungsten.task.FastNavigator.navTowerAllowedFarGoal,
                kaptainwutax.tungsten.task.FastNavigator.navPartialBuildWalked,
                adris.altoclef.chains.MobDefenseChain.mdCreeperAvoid,
                kaptainwutax.tungsten.path.fast.FastPlanner.planPartialByCoef,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartSnapRefusedOnGround,
                adris.altoclef.tasks.movement.GetToEntityTask.entityLongHaul,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkImmediate,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaClosedInBand,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobTicks,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobClosing,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobSwings,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobHandoff,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaMobYielded,
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.throwawayRestocked,
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.throwawayRefused,
                kaptainwutax.tungsten.task.PillarTask.pillarColumnRefused,
                kaptainwutax.tungsten.task.FastNavigator.navTowerRefusedBelow,
                adris.altoclef.trackers.BlockScanner.scanCoolOffLifted,
                adris.altoclef.trackers.EntityTracker.entityCoolOffLifted,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcBanLifted,
                adris.altoclef.trackers.blacklisting.AbstractObjectBlacklist.blacklistExpired,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbLidDug,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbLidNoReach,
                kaptainwutax.tungsten.path.movements.MovementSwim.swimLevelAimTicks,
                kaptainwutax.tungsten.task.FastNavigator.navWetLegQueued,
                kaptainwutax.tungsten.task.FastNavigator.navWetLegRefused,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerIntoHole,
                kaptainwutax.tungsten.task.PillarTask.pillarVineTicks,
                kaptainwutax.tungsten.task.PillarTask.pillarVineMet,
                kaptainwutax.tungsten.path.PlaceRules.placeRefusedRecently,
                kaptainwutax.tungsten.task.FastNavigator.navPhysicsFailed,
                kaptainwutax.tungsten.task.FastNavigator.navPhysicsGaveUp,
                kaptainwutax.tungsten.path.PathFinder.physicsBudgetOut,
                kaptainwutax.tungsten.path.PathFinder.physicsBudgetOutSalvaged,
                kaptainwutax.tungsten.task.FastNavigator.navArrivalRefusedByGoal,
                adris.altoclef.chains.MobDefenseChain.mdCreeperUnseenNear,
                adris.altoclef.chains.PlayerInteractionFixChain.fixToolSwaps,
                adris.altoclef.control.KillAura.kaAuraOutOfReach,
                adris.altoclef.control.KillAura.kaAuraEquip,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropDeepRepriced,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdRouteRefused,
                kaptainwutax.tungsten.path.fast.FastPlanner.planCreeperRefused,
                kaptainwutax.tungsten.path.fast.FastPlanner.planCreeperPriced,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbToolEquipped,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbAimWait,
                kaptainwutax.tungsten.helpers.BlockBreakHelper.screenReleases,
                kaptainwutax.tungsten.task.FastNavigator.navFeetCleared,
                kaptainwutax.tungsten.task.FastNavigator.navFeetRefused,
                kaptainwutax.tungsten.task.PillarTask.pillarThinFeet,
                kaptainwutax.tungsten.task.PillarTask.pillarNoRung,
                kaptainwutax.tungsten.path.fast.FastPlanner.planPillarInsideRefused,
                kaptainwutax.tungsten.path.fast.FastPlanner.planPillarFeetCleared,
                adris.altoclef.tasks.InteractWithBlockTask.iwStallFailed,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.pdGoalLeft,
                adris.altoclef.tasks.movement.GetToDropTask.dropMoved,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.puWoodFirst,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.puFeedsSkipped,
                kaptainwutax.tungsten.task.FastNavigator.navPartialWalked,
                kaptainwutax.tungsten.task.FastNavigator.navNoPartialBelow,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.pursuitRestarts,
                adris.altoclef.tasks.movement.PickupDroppedItemTask.pursuitMaxSec,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.entityBudgetSpent,
                adris.altoclef.chains.GameMenuTaskChain.gmDisconnect,
                adris.altoclef.chains.GameMenuTaskChain.gmReconnectSet,
                adris.altoclef.chains.GameMenuTaskChain.gmGuardBlocked,
                adris.altoclef.chains.GameMenuTaskChain.gmConnectCalled,
                adris.altoclef.control.SlotHandler.shLastBlacklistedSlot,
                adris.altoclef.tasks.slot.EnsureFreeCursorSlotTask.cursorGaveUp,
                adris.altoclef.control.SlotHandler.shBanDropped,
                adris.altoclef.control.SlotHandler.shBanDecayed,
                adris.altoclef.control.SlotHandler.shBanClearedOnRespawn,
                adris.altoclef.control.SlotHandler.shBanUnattributed,
                adris.altoclef.control.SlotHandler.shBanDropSlot,
                kaptainwutax.tungsten.path.movements.MovementQueue.qLost,
                kaptainwutax.tungsten.path.movements.MovementQueue.qStatusFail,
                kaptainwutax.tungsten.path.movements.MovementQueue.qRefused,
                kaptainwutax.tungsten.path.movements.MovementQueue.qShort,
                kaptainwutax.tungsten.path.movements.MovementQueue.qVetoed,
                kaptainwutax.tungsten.path.movements.MovementQueue.qNoClass,
                kaptainwutax.tungsten.path.movements.MovementQueue.qNullEdge,
                kaptainwutax.tungsten.path.movements.MovementQueue.qExpandedCells,
                kaptainwutax.tungsten.path.movements.MovementQueue.qExpandedRuns,
                kaptainwutax.tungsten.path.movements.MovementQueue.qExpandRefused,
                kaptainwutax.tungsten.path.movements.MovementQueue.qExpandNoFloor,
                kaptainwutax.tungsten.path.movements.MovementQueue.qExpandSample,
                kaptainwutax.tungsten.path.movements.MovementQueue.qRebased,
                kaptainwutax.tungsten.path.movements.MovementQueue.qOffRoute,
                kaptainwutax.tungsten.path.movements.MovementQueue.qUnreachReplan,
                kaptainwutax.tungsten.combat.CombatPathfinder.gridCornerRefused,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbFarRetried,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbFarCondemned,
                kaptainwutax.tungsten.path.fast.FastPlanner.planCalls,
                kaptainwutax.tungsten.path.fast.FastPlanner.planLastExpanded,
                kaptainwutax.tungsten.path.fast.FastPlanner.planLastMs,
                kaptainwutax.tungsten.path.fast.FastPlanner.planLastSize,
                kaptainwutax.tungsten.path.fast.FastPlanner.planZeroExpand,
                kaptainwutax.tungsten.path.fast.FastPlanner.planExpand0,
                kaptainwutax.tungsten.path.fast.FastPlanner.planExpand1,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartRescued,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartSnapped,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartNoSupport,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartSupportedNoKids,
                kaptainwutax.tungsten.path.fast.FastPlanner.planStartIsGoal,
                kaptainwutax.tungsten.path.fast.FastPlanner.planAtGoalExact,
                kaptainwutax.tungsten.path.fast.FastPlanner.planAtGoalYTol,
                kaptainwutax.tungsten.path.fast.FastPlanner.planAtGoalDump(),
                kaptainwutax.tungsten.combat.CombatPathfinder.cpCalls,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpExhausted,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpStub,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpCells,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpDistinct,
                kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalDropped,
                kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalExpanded,
                kaptainwutax.tungsten.combat.CombatPathfinder.gridDiagonalUnturnable,
                kaptainwutax.tungsten.task.FastNavigator.navShortRes,
                kaptainwutax.tungsten.task.FastNavigator.navEmptyRes,
                kaptainwutax.tungsten.task.FastNavigator.navIncomplete,
                kaptainwutax.tungsten.task.FastNavigator.navDeadEnd,
                kaptainwutax.tungsten.task.FastNavigator.navOkRes,
                kaptainwutax.tungsten.task.FastNavigator.navBridgeRescued,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerHoleHeld,
                kaptainwutax.tungsten.task.BlockPathWalker.dirHazardAhead,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerLavaHeld,
                kaptainwutax.tungsten.path.RouteHazards.refusedWalker,
                kaptainwutax.tungsten.path.RouteHazards.refusedExecutor,
                kaptainwutax.tungsten.path.RouteHazards.refusedQueue,
                kaptainwutax.tungsten.path.RouteHazards.segmentsChecked,
                kaptainwutax.tungsten.task.BlockPathWalker.guardYieldedToRoute,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpLavaMarginKept,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpLavaMarginDropped,
                kaptainwutax.tungsten.combat.CombatPathfinder.cpCliffMargin,
                adris.altoclef.tasks.construction.DestroyBlockTask.underfootRefused,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerNoSprintOvershoot,
                kaptainwutax.tungsten.path.BreakRules.refusedNextToLava,
                kaptainwutax.tungsten.path.movements.MovementDiagonal.diagonalWalled,
                kaptainwutax.tungsten.task.FastNavigator.navPlannedFromStaleTail,
                kaptainwutax.tungsten.task.FastNavigator.navWatchdogUngagged,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerYieldedToExecutor,
                kaptainwutax.tungsten.task.BlockPathWalker.walkerYieldedToMiner,
                kaptainwutax.tungsten.task.BlockPathWalker.tickOff,
                kaptainwutax.tungsten.task.BlockPathWalker.tickBfs,
                kaptainwutax.tungsten.task.BlockPathWalker.tickDir,
                kaptainwutax.tungsten.path.movements.MovementQueue.qParkour,
                kaptainwutax.tungsten.path.movements.MovementQueue.qAdmitMismatch,
                kaptainwutax.tungsten.path.movements.MovementQueue.qPrepTicks,
                kaptainwutax.tungsten.path.movements.MovementQueue.qRunTicks,
                kaptainwutax.tungsten.path.movements.Movement.blindPrepGaveUp,
                kaptainwutax.tungsten.path.movements.MovementQueue.qNullRoute,
                kaptainwutax.tungsten.path.PathFinder.searchGaveUp,
                kaptainwutax.tungsten.path.PathFinder.searchGaveUpSalvaged,
                adris.altoclef.tasks.resources.MineAndCollectTask.mineRetarget,
                adris.altoclef.tasks.resources.MineAndCollectTask.mineRetargetCm,
                adris.altoclef.tasks.resources.MineAndCollectTask.mineRetargetBack,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcTick,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcNewPursuit,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcRetryOld,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcHold,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcWander,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcNone,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcSame,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcGaveUp,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcClockReset,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcResetJumpCm,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcMoving,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStill,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcGaveUpIdle,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStillNear,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcStillFar,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcFilled,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcShort,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcFromOutput,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcWait,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcInvalidSlot,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcInFlight,
                adris.altoclef.tasks.CraftGenericManuallyTask.mcSlotSwitched,
                adris.altoclef.tasks.resources.MineAndCollectTask.toolSwaps,
                adris.altoclef.trackers.CraftingRecipeTracker.recipesKnown,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTicks,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderMovedCm,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderCheckOk,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderCheckTrip,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderFailPeak,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderResetDenied,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderKeysKept,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTungPicked,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTungDriven,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTargetUnstandable,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTargetUnstandable,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderSpiralHeld,
                adris.altoclef.control.Nav.stallWhyLock,
                adris.altoclef.control.Nav.stallWhySearch,
                adris.altoclef.control.Nav.stallWhyExec,
                adris.altoclef.control.Nav.stallWhyQueue,
                adris.altoclef.control.Nav.stallWhyWalker,
                adris.altoclef.control.Nav.stallExecBreak,
                adris.altoclef.control.Nav.stallExecPlace,
                adris.altoclef.control.Nav.stallExecReplay,
                adris.altoclef.control.Nav.stallExecArmed,
                adris.altoclef.control.Nav.stallExecIdxStuck,
                adris.altoclef.control.Nav.stallExecWorkSeen,
                adris.altoclef.control.Nav.stallExecWorkBlind,
                adris.altoclef.control.Nav.stallExecMining,
                adris.altoclef.control.Nav.stallExecQueuedOnly,
                adris.altoclef.control.Nav.stallExecPlacingOnly,
                kaptainwutax.tungsten.path.PathExecutor.mineHits,
                kaptainwutax.tungsten.path.PathExecutor.mineNoProgress,
                adris.altoclef.control.InputControls.attackStealers(),
                adris.altoclef.chains.MobDefenseChain.fireReleaseSkipped,
                kaptainwutax.tungsten.path.PathExecutor.breakOnTarget,
                kaptainwutax.tungsten.path.PathExecutor.breakOffTarget,
                kaptainwutax.tungsten.path.PathExecutor.breakAimedElsewhere,
                kaptainwutax.tungsten.path.PathExecutor.breakAimedAtNothing,
                kaptainwutax.tungsten.path.PathExecutor.breakAbortTimeout,
                kaptainwutax.tungsten.path.PathExecutor.breakAbortReach,
                kaptainwutax.tungsten.path.PathExecutor.breakReachNear,
                kaptainwutax.tungsten.path.PathExecutor.breakReachMid,
                kaptainwutax.tungsten.path.PathExecutor.breakReachFar,
                kaptainwutax.tungsten.path.PathExecutor.lastReachAbort,
                kaptainwutax.tungsten.path.PathExecutor.breakOccluded,
                kaptainwutax.tungsten.path.PathExecutor.breakAimInTransit,
                kaptainwutax.tungsten.path.PathExecutor.breakOccluderInPlan,
                kaptainwutax.tungsten.path.PathExecutor.breakOccluderForeign,
                kaptainwutax.tungsten.path.PathExecutor.breakClearedOccluder,
                kaptainwutax.tungsten.path.PathExecutor.breakOccluderProtected,
                kaptainwutax.tungsten.path.PathExecutor.lastBreakMiss,
                adris.altoclef.tasks.movement.TimeoutWanderTask.wanderTripBlocked,
                kaptainwutax.tungsten.path.PathFinder.emptyPathRefused,
                kaptainwutax.tungsten.path.PathFinder.guideVanished,
                kaptainwutax.tungsten.path.PathFinder.guideVanishedSalvaged,
                kaptainwutax.tungsten.path.PathFinder.searchAborted,
                kaptainwutax.tungsten.path.PathFinder.emitCount,
                kaptainwutax.tungsten.path.PathFinder.emitTotalNodes,
                kaptainwutax.tungsten.path.PathFinder.emitFresh,
                kaptainwutax.tungsten.path.PathFinder.emitAppended,
                kaptainwutax.tungsten.path.PathFinder.tryEmitCalls,
                kaptainwutax.tungsten.path.PathFinder.tryEmitStationary,
                kaptainwutax.tungsten.path.PathFinder.tryEmitMoving,
                kaptainwutax.tungsten.path.PathFinder.goalTests,
                kaptainwutax.tungsten.path.PathFinder.nearestApproachCm,
                kaptainwutax.tungsten.path.PathFinder.lastGoalPair,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapAsked,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapMoved,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapFailed,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapToSelf,
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.snapToSelfDump(),
                adris.altoclef.tasks.movement.CustomBaritoneGoalTask.arrivedAtSnap,
                kaptainwutax.tungsten.path.PathFinder.guideInfo,
                kaptainwutax.tungsten.path.PathFinder.guideIdxReached,
                kaptainwutax.tungsten.path.PathFinder.relaxedGuideDropped,
                kaptainwutax.tungsten.path.PathFinder.gvpSamples,
                kaptainwutax.tungsten.path.PathFinder.gvpTinyGuide,
                kaptainwutax.tungsten.path.PathFinder.gvpStuckAtStart,
                kaptainwutax.tungsten.path.PathFinder.gvpReachedGuideEnd,
                kaptainwutax.tungsten.path.PathFinder.gvpNoGuide,
                kaptainwutax.tungsten.path.PathFinder.guideFromFast,
                kaptainwutax.tungsten.path.PathFinder.guideFromFastNowhere,
                kaptainwutax.tungsten.path.PathFinder.guideFromCoarse,
                kaptainwutax.tungsten.path.PathFinder.guideFromCoarseNowhere,
                kaptainwutax.tungsten.path.PathFinder.truncCut,
                kaptainwutax.tungsten.path.PathFinder.truncCutToOneNode,
                kaptainwutax.tungsten.path.PathFinder.fastNowhereTruncated,
                kaptainwutax.tungsten.path.PathFinder.fastNowhereOther,
                kaptainwutax.tungsten.path.PathFinder.coarseNowhereDump(),
                kaptainwutax.tungsten.path.PathFinder.gvpHopDump(),
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.fallCheckRun,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.fallCheckRefused,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smartKept,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smartDropped,
                kaptainwutax.tungsten.path.PathFinder.resumeLetItFinish,
                kaptainwutax.tungsten.path.PathFinder.stopByDump(),
                kaptainwutax.tungsten.path.PathFinder.stallSpared,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsComplete,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsTimeout,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStopped,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsExhausted,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsClosestCm,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsFindCalls,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsSearchCalls,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsLoopIters,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStub,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStubHadCloser,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsStubCloserCm,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.bsClosestUsed,
                kaptainwutax.tungsten.path.PathFinder.salvageEmit,
                kaptainwutax.tungsten.path.PathFinder.salvageEmitNodes,
                kaptainwutax.tungsten.path.PathFinder.resetEmit,
                kaptainwutax.tungsten.path.PathFinder.resetEmitNodes,
                kaptainwutax.tungsten.path.PathFinder.resetEmitRefused,
                kaptainwutax.tungsten.path.PathFinder.resetNoGain,
                kaptainwutax.tungsten.path.PathFinder.rawChildren,
                kaptainwutax.tungsten.path.PathFinder.validAfterFilter,
                kaptainwutax.tungsten.path.PathFinder.expandedChildren,
                kaptainwutax.tungsten.path.Node.rejJumpSneak,
                kaptainwutax.tungsten.path.Node.rejAtWaypoint,
                kaptainwutax.tungsten.path.Node.rejSneakAir,
                kaptainwutax.tungsten.path.Node.rejSneakJump,
                kaptainwutax.tungsten.path.Node.paramsOffered,
                kaptainwutax.tungsten.path.Node.createCalls,
                kaptainwutax.tungsten.path.Node.sweepKept,
                kaptainwutax.tungsten.path.Node.sweepNarrowed,
                kaptainwutax.tungsten.path.PathFinder.salvageEmit,
                kaptainwutax.tungsten.path.PathFinder.salvageEmitNodes,
                adris.altoclef.tasks.construction.DestroyBlockTask.dbResetDenied,
                adris.altoclef.util.progresscheck.MovementProgressChecker.airProgressDenied,
                adris.altoclef.chains.WorldSurvivalChain.lavaEscapeTicks,
                adris.altoclef.chains.WorldSurvivalChain.lavaCondHazard,
                adris.altoclef.chains.WorldSurvivalChain.lavaCondAllowed,
                adris.altoclef.chains.WorldSurvivalChain.survivalEntered,
                adris.altoclef.chains.WorldSurvivalChain.survivalPastGuard,
                adris.altoclef.tasks.container.CraftInTableTask.tblAsked,
                adris.altoclef.tasks.container.CraftInTableTask.tblFound,
                adris.altoclef.tasks.container.CraftInTableTask.tblLastDist,
                adris.altoclef.tasks.container.CraftInTableTask.tblLocal,
                adris.altoclef.trackers.BlockScanner.scanStarted,
                adris.altoclef.trackers.BlockScanner.scanDone,
                adris.altoclef.trackers.BlockScanner.scanChunks,
                adris.altoclef.trackers.BlockScanner.scanScanned,
                adris.altoclef.trackers.BlockScanner.scanMs,
                adris.altoclef.control.Nav.navUnsafeAir,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smSelected,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.smMoves,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.SmartMoves.waterMoves,
                kaptainwutax.tungsten.path.PathFinder.physicsRanOut,
                kaptainwutax.tungsten.path.PathFinder.physicsRanOutSalvaged,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.blockRanOut,
                kaptainwutax.tungsten.path.PathFinder.fallGuardRetries,
                kaptainwutax.tungsten.path.Node.fallMovesRejected,
                kaptainwutax.tungsten.path.Node.fallHarmlessAllowed,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.blockFallHarmless,
                kaptainwutax.tungsten.path.Node.fallPriced,
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode.blockFallPriced,
                kaptainwutax.tungsten.path.PathFinder.gaveUpFallRetry,
                kaptainwutax.tungsten.path.PathFinder.wallSkipRefused,
                kaptainwutax.tungsten.path.PathFinder.wallAlreadyAir,
                kaptainwutax.tungsten.path.PathExecutor.gotoResumedFromSearch,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropAsked,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropSeen,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.dropNearExempt,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanAccepted,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanUnreachable,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanNoBreak,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanBelowFeet,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanUnderfoot,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.scanEnclosed,
                adris.altoclef.control.Nav.navStopped,
                adris.altoclef.control.Nav.navStoppedLive,
                adris.altoclef.control.Nav.navSearchOnly,
                adris.altoclef.util.goals.AltoGoal.FLEE_RELOCATED.get(),
                adris.altoclef.util.goals.AltoGoal.FLEE_NO_SPOT.get(),
                adris.altoclef.util.helpers.TungstenHelper.lockBarren,
                adris.altoclef.util.helpers.TungstenHelper.lockProductive,
                adris.altoclef.util.helpers.TungstenHelper.findRefused,
                adris.altoclef.util.helpers.TungstenHelper.barrenGeometry(),
                adris.altoclef.util.helpers.TungstenHelper.lockTicks,
                adris.altoclef.util.helpers.TungstenHelper.lockSearching,
                adris.altoclef.util.helpers.TungstenHelper.lockExecuting,
                adris.altoclef.util.helpers.TungstenHelper.lockWalking,
                adris.altoclef.util.helpers.TungstenHelper.lockQueue,
                adris.altoclef.util.helpers.TungstenHelper.lockIdle,
                adris.altoclef.util.helpers.TungstenHelper.lockMoved,
                adris.altoclef.util.helpers.TungstenHelper.lockDroppedIdle,
                adris.altoclef.util.helpers.TungstenHelper.lockRetargetDone,
                adris.altoclef.util.helpers.TungstenHelper.lockRetargetSkipped,
                adris.altoclef.util.helpers.WorldHelper.BreakStats.cbHardness,
                adris.altoclef.util.helpers.WorldHelper.BreakStats.cbAvoid,
                adris.altoclef.util.helpers.WorldHelper.BreakStats.cbPlausible,
                adris.altoclef.util.helpers.WorldHelper.BreakStats.cbReach,
                adris.altoclef.settings.AltoClefSettings.avoidHitSet,
                adris.altoclef.settings.AltoClefSettings.avoidHitPred,
                adris.altoclef.settings.AltoClefSettings.avoidPredCount,
                adris.altoclef.BotBehaviour.breakAvoidersRegistered,
                adris.altoclef.BotBehaviour.lastBreakAvoiderBy,
                adris.altoclef.BotBehaviour.breakAvoiderInstalledBy,
                adris.altoclef.trackers.EntityTracker.etItemsSeen,
                adris.altoclef.trackers.EntityTracker.etItemsGrounded,
                kaptainwutax.tungsten.path.movements.Movement.sprintTicks,
                kaptainwutax.tungsten.path.movements.Movement.moveTicks,
                kaptainwutax.tungsten.combat.CombatController.lowHpTicks,
                kaptainwutax.tungsten.combat.CombatController.lowHpDeclined,
                kaptainwutax.tungsten.combat.CombatController.standOffDeclined,
                kaptainwutax.tungsten.combat.CombatController.hurtTicks,
                kaptainwutax.tungsten.combat.CombatController.hurtAdvancing,
                kaptainwutax.tungsten.combat.CombatController.hurtBackingOff,
                kaptainwutax.tungsten.combat.DamageWatch.hurtWindow,
                kaptainwutax.tungsten.combat.DamageWatch.hurtWhileControlled,
                kaptainwutax.tungsten.combat.DamageWatch.disengageTicks,
                kaptainwutax.tungsten.combat.DamageWatch.disengageSpells,
                kaptainwutax.tungsten.combat.CombatController.controlTicks,
                kaptainwutax.tungsten.combat.CombatController.cqEntry,
                kaptainwutax.tungsten.combat.CombatController.cqNoLos,
                kaptainwutax.tungsten.combat.CombatController.cqTookFromPursue,
                kaptainwutax.tungsten.combat.SafetySystem.losCalls,
                kaptainwutax.tungsten.combat.SafetySystem.losClosest,
                kaptainwutax.tungsten.combat.SafetySystem.losSample,
                kaptainwutax.tungsten.combat.SafetySystem.losNone,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaTungstenTicks,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaTaskTicks,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaCanHitTicks,
                adris.altoclef.tasks.entity.AbstractKillEntityTask.kaEquipTicks,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteGate,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteInRange,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteHungry,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteFalling,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteMlg,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteUnsafe,
                adris.altoclef.tasks.entity.AbstractDoToEntityTask.dteItemNearNotHittable,
                adris.altoclef.chains.MobDefenseChain.mdTungstenTicks,
                adris.altoclef.chains.MobDefenseChain.mdAuraTungstenTicks,
                adris.altoclef.chains.MobDefenseChain.mdFleeStuck,
                adris.altoclef.chains.MobDefenseChain.mdFinishContact,
                adris.altoclef.tasks.movement.CombatShelterTask.started,
                adris.altoclef.tasks.movement.CombatShelterTask.sealedCount,
                adris.altoclef.tasks.movement.CombatShelterTask.gaveUp,
                adris.altoclef.tasks.entity.TunnelStandTask.started,
                adris.altoclef.tasks.entity.TunnelStandTask.reached,
                adris.altoclef.tasks.entity.TunnelStandTask.clearedCount,
                adris.altoclef.tasks.entity.TunnelStandTask.unusedCount,
                adris.altoclef.chains.MobDefenseChain.mdFleeShooter,
                adris.altoclef.chains.MobDefenseChain.mdFarTicks,
                adris.altoclef.chains.MobDefenseChain.mdFarGapMilli,
                adris.altoclef.chains.MobDefenseChain.mdArrows,
                adris.altoclef.chains.MobDefenseChain.mdArrows == 0 ? 0.0
                        : adris.altoclef.chains.MobDefenseChain.mdArrowGapMilli
                          / 1000.0 / adris.altoclef.chains.MobDefenseChain.mdArrows,
                adris.altoclef.chains.MobDefenseChain.mdArrowGapMaxMilli / 1000.0,
                adris.altoclef.chains.MobDefenseChain.mdDraws,
                adris.altoclef.chains.MobDefenseChain.mdDrawTicks,
                adris.altoclef.chains.MobDefenseChain.mdDrawMaxTicks,
                adris.altoclef.chains.MobDefenseChain.mdDraws == 0 ? 0.0
                        : adris.altoclef.chains.MobDefenseChain.mdDrawGapMilli
                          / 1000.0 / adris.altoclef.chains.MobDefenseChain.mdDraws,
                adris.altoclef.chains.MobDefenseChain.mdBandTicks,
                adris.altoclef.chains.MobDefenseChain.mdBandToFirstSwing,
                adris.altoclef.chains.MobDefenseChain.mdDodgeYielded,
                kaptainwutax.tungsten.combat.ApproachLatch.latched,
                kaptainwutax.tungsten.combat.ApproachLatch.declined,
                adris.altoclef.chains.WorldSurvivalChain.breakFailClaimed,
                adris.altoclef.chains.WorldSurvivalChain.breakFailOutOfReach,
                adris.altoclef.chains.WorldSurvivalChain.breakFailBuried,
                adris.altoclef.chains.WorldSurvivalChain.breakBanWide,
                adris.altoclef.chains.WorldSurvivalChain.breakFailRetried,
                adris.altoclef.tasksystem.TaskRunner.chainTicksDump(),
                adris.altoclef.chains.UnstuckChain.strandedRescues,
                adris.altoclef.chains.UnstuckChain.strandedSkippedDigging,
                adris.altoclef.chains.UnstuckChain.unstuckOwnedTicks,
                adris.altoclef.chains.UnstuckChain.rescueNearPrevious,
                adris.altoclef.chains.UnstuckChain.rescueMovedOn,
                adris.altoclef.chains.UnstuckChain.lastSkip
                        + "@" + adris.altoclef.chains.UnstuckChain.lastSkipSize,
                adris.altoclef.chains.UnstuckChain.lastRealSkip,
                adris.altoclef.chains.UnstuckChain.unstuckAcrobaticsSuppressed,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcReofferedBanned,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcRefusedBanned,
                adris.altoclef.util.helpers.TungstenHelper.tpNotLoaded,
                adris.altoclef.util.helpers.TungstenHelper.tpFailCount,
                adris.altoclef.util.helpers.TungstenHelper.tpBarren,
                adris.altoclef.util.helpers.TungstenHelper.tpCooldown,
                adris.altoclef.util.helpers.TungstenHelper.tpBarrenBypassed,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickFar,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickTotal,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickFarthest,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickCalls,
                adris.altoclef.tasks.resources.MineAndCollectTask.MineOrCollectTask.minePickDrop,
                adris.altoclef.tasks.AbstractDoToClosestObjectTask.dcPursuitFarthest,
                adris.altoclef.chains.UnstuckChain.gpAppended,
                adris.altoclef.chains.UnstuckChain.gpNotInGame,
                adris.altoclef.chains.UnstuckChain.gpPaused,
                adris.altoclef.chains.UnstuckChain.gpNoUserTask,
                adris.altoclef.chains.UnstuckChain.gpContainer,
                adris.altoclef.chains.MobDefenseChain.mdDodgeTaskTicks,
                adris.altoclef.chains.MobDefenseChain.mdDodgeTaskTicks == 0 ? 0.0
                        : adris.altoclef.chains.MobDefenseChain.mdDodgeTaskGapMilli
                          / 1000.0 / adris.altoclef.chains.MobDefenseChain.mdDodgeTaskTicks,
                adris.altoclef.chains.MobDefenseChain.mdDamageDealtTenths / 10.0,
                adris.altoclef.chains.MobDefenseChain.mdDamageSeenTenths / 10.0,
                adris.altoclef.chains.MobDefenseChain.mdLedgerTicks,
                adris.altoclef.chains.MobDefenseChain.mdDropTiny,
                adris.altoclef.chains.MobDefenseChain.mdDropPartial,
                adris.altoclef.chains.MobDefenseChain.mdDropFlat,
                adris.altoclef.chains.MobDefenseChain.mdDropCrit,
                kaptainwutax.tungsten.combat.DamageWatch.takeTiny,
                kaptainwutax.tungsten.combat.DamageWatch.takePartial,
                kaptainwutax.tungsten.combat.DamageWatch.takeFlat,
                kaptainwutax.tungsten.combat.DamageWatch.takeBig,
                kaptainwutax.tungsten.combat.WeaponSelector.slotSyncSent,
                kaptainwutax.tungsten.combat.WeaponSelector.slotReasserted,
                kaptainwutax.tungsten.combat.TriggerBot.gCritSprintReleased,
                kaptainwutax.tungsten.combat.WeaponSelector.strayAttackTicks,
                kaptainwutax.tungsten.combat.WeaponSelector.strayAttackWithNonWeapon,
                kaptainwutax.tungsten.combat.TriggerBot.gSwingHeldForSwitch,
                kaptainwutax.tungsten.combat.CombatController.lowHpByLosing,
                kaptainwutax.tungsten.combat.CombatController.lowHpHeldWithBow,
                kaptainwutax.tungsten.task.PunkPlayerTask.pRestartKept,
                adris.altoclef.chains.MobDefenseChain.mdSwingHits,
                kaptainwutax.tungsten.task.ProjectileDodge.driveTicks,
                kaptainwutax.tungsten.combat.CombatController.hopWind,
                kaptainwutax.tungsten.combat.CombatController.hopAir,
                kaptainwutax.tungsten.combat.CombatController.hopEdge,
                kaptainwutax.tungsten.combat.CombatController.hopInterval,
                kaptainwutax.tungsten.combat.CombatController.hopUnsafe,
                kaptainwutax.tungsten.combat.CombatController.hopFired,
                kaptainwutax.tungsten.combat.CombatController.hopDodge,
                // ORDER MATTERS AND IT IS NOT COMMENTED ANYWHERE ELSE: these arguments are
                // positional against the format string above, so a float slotted where the %d
                // for mdPillarD sits makes String.format throw and placeStats return EMPTY --
                // which silently blanks EVERY counter the bench reads, not just this one.
                // Caught by the stats line coming back with length zero.
                adris.altoclef.chains.MobDefenseChain.mdPillarDefence,
                adris.altoclef.chains.MobDefenseChain.mdDamageTaken,
                // hits/damage/avgGap/maxGap/rangedHits, ticked from the CLIENT so it
                // survives courses where altoclef's chain loop never runs (mdCalls=0).
                kaptainwutax.tungsten.combat.DamageWatch.hits,
                kaptainwutax.tungsten.combat.DamageWatch.damage,
                kaptainwutax.tungsten.combat.DamageWatch.hits == 0 ? 0.0
                        : kaptainwutax.tungsten.combat.DamageWatch.gapSum / kaptainwutax.tungsten.combat.DamageWatch.hits,
                kaptainwutax.tungsten.combat.DamageWatch.gapMax,
                kaptainwutax.tungsten.combat.DamageWatch.rangedHits,
                kaptainwutax.tungsten.combat.DamageWatch.deathsSeen,
                kaptainwutax.tungsten.combat.DamageWatch.unattributedHits,
                kaptainwutax.tungsten.combat.DamageWatch.dmgFall,
                kaptainwutax.tungsten.combat.DamageWatch.dmgLava,
                kaptainwutax.tungsten.combat.DamageWatch.dmgFire,
                kaptainwutax.tungsten.combat.DamageWatch.dmgDrown,
                kaptainwutax.tungsten.combat.DamageWatch.dmgOther,
                kaptainwutax.tungsten.combat.DamageWatch.worstFallHeight,
                kaptainwutax.tungsten.combat.CombatController.strafeFarTicks,
                kaptainwutax.tungsten.combat.CombatController.strafeNearTicks,
                kaptainwutax.tungsten.combat.DamageWatch.voidEntries,
                kaptainwutax.tungsten.combat.DamageWatch.voidTicks,
                kaptainwutax.tungsten.combat.DamageWatch.lastFall,
                adris.altoclef.chains.MobDefenseChain.mdHitFront,
                adris.altoclef.chains.MobDefenseChain.mdHitBack,
                adris.altoclef.chains.MobDefenseChain.mdHitLeft,
                adris.altoclef.chains.MobDefenseChain.mdHitRight,
                adris.altoclef.chains.MobDefenseChain.mdHitCount == 0 ? 0.0
                        : adris.altoclef.chains.MobDefenseChain.mdHitDistSum
                                / adris.altoclef.chains.MobDefenseChain.mdHitCount,
                adris.altoclef.chains.MobDefenseChain.mdHitDistMax,
                adris.altoclef.chains.MobDefenseChain.mdBowTicks,
                // ARROWS ACTUALLY LOOSED. bow_flee and bow_flee_hard both record hits=0 over ~20
                // shot requests a run, and nothing could say which of three very different things
                // that means: never drew, drew and missed, or hit while the course's own detector
                // (hp_drop_events, min_dist=5) looked past it. BowShooter has counted this all
                // along in getShotsFired() -- and NOTHING called it, which is the same shape as
                // mdFleeStuck earlier today: a counter that exists and cannot be read is not
                // instrumentation. Reset with the others in resetRunCounters.
                kaptainwutax.tungsten.task.BowShooter.getShotsFired(),
                // ...and the arrows the ABORT paths threw, which shotsFired never counted. Vanilla
                // fires on key release past ~3 ticks of draw, so "aborted" draws are wild shots,
                // not cancelled ones. PREDICTION SET BEFORE THE RUN, per RULE ONE: on bow_flee,
                // which requests ~20 and reported bowShots=6, bowWild should land near 14. Zero
                // would mean the aborts are not happening and this reading is wrong.
                kaptainwutax.tungsten.task.BowShooter.getWildShots(),
                kaptainwutax.tungsten.task.BowShooter.getNoSolution(),
                kaptainwutax.tungsten.task.BowShooter.getRestarts(),
                // WHICH half of the shot ran out of time. A bow course that goes red cannot
                // otherwise say whether the TURN never arrived (bowAimTO) or the release gate was
                // unreachable (bowDrawTO) — and those want opposite fixes. bowBestMiss is how close
                // the last draw ever came to the gate, in blocks: a value hovering just above the
                // threshold means the gate is nearly reachable, a large one means it is not.
                kaptainwutax.tungsten.task.BowShooter.getAimTimeouts(),
                kaptainwutax.tungsten.task.BowShooter.getDrawTimeouts(),
                kaptainwutax.tungsten.task.BowShooter.getBestMiss(),
                // Ticks spent FACING the target. Vanilla refuses to sprint without forward input,
                // so this is time spent walking backwards — measured on bow_flee at 1.47 blocks/s
                // of ground lost. Against a 60s course that requests a shot every 3s, this number
                // decides whether holding 12 blocks is even possible.
                kaptainwutax.tungsten.task.BowShooter.getFacingTicks(),
                // Shots refused because a live flee order had no distance to spare. Reading this
                // beside bowShots says whether the bot is kiting in bursts or just not shooting.
                kaptainwutax.tungsten.task.BowShooter.getDeclinedTooClose(),
                // held / ran / plans -- see RunAwayTask.fleeHeld for what decides bow_flee's
                // last two reds. Story first, counter second: this exists to refute or confirm
                // "flight is stop-start" before a line of that logic is touched.
                kaptainwutax.tungsten.task.RunAwayTask.fleeHeld,
                // held / SEARCHING / running / plans. Searching used to be folded into
                // running, which hid ~14s of a 60s course spent standing still looking
                // for a path -- PathFinder.active means a search is in flight, not motion.
                kaptainwutax.tungsten.task.RunAwayTask.fleeSearch,
                kaptainwutax.tungsten.task.RunAwayTask.fleeRan,
                kaptainwutax.tungsten.task.RunAwayTask.fleePlans,
                kaptainwutax.tungsten.task.RunAwayTask.fleeDriveTicks,
                kaptainwutax.tungsten.task.RunAwayTask.fleeDriveBlocked,
                kaptainwutax.tungsten.path.movements.MovementQueue.qBurnedInPlace,
                kaptainwutax.tungsten.path.movements.MovementQueue.qTeleported,
                kaptainwutax.tungsten.path.movements.MovementQueue.qStuckNoMove,
                kaptainwutax.tungsten.path.movements.MovementQueue.stuckScenes(),
                kaptainwutax.tungsten.path.PathFinder.staleRootRejections,
                kaptainwutax.tungsten.path.movements.Movement.placeRequested,
                kaptainwutax.tungsten.path.movements.Movement.placeOnCooldown,
                kaptainwutax.tungsten.path.movements.Movement.placeNoHit,
                kaptainwutax.tungsten.path.movements.Movement.placeClicked,
                kaptainwutax.tungsten.path.movements.Movement.motionSteered,
                // The shared rate gate every placement now passes through — gateHeld is how many
                // clicks it swallowed, i.e. proof the limit is doing something rather than compiling.
                adris.altoclef.tasks.slot.MoveItemToSlotTask.mvTicks,
                adris.altoclef.tasks.slot.MoveItemToSlotTask.mvBlocked,
                adris.altoclef.tasks.slot.MoveItemToSlotTask.mvPickup,
                adris.altoclef.tasks.slot.MoveItemToSlotTask.mvPlace,
                adris.altoclef.tasks.slot.MoveItemToSlotTask.mvNoSource,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbTicks,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbNoLook,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbRefused,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbOk,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbWander,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbProgFail,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbLocate,
                adris.altoclef.tasks.construction.PlaceBlockNearbyTask.pnbNoSpot,
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.gatedThrough,
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.gatedByCooldown,
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued(),
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.placedFromQueue(),
                // Rule ONE for the entity-approach release: proof it RAN, not that it compiled.
                adris.altoclef.tasks.movement.GetToEntityTask.entityReleased,
                adris.altoclef.tasks.movement.GetToEntityTask.entityWandered,
                adris.altoclef.trackers.EntityTracker.idAsked,
                adris.altoclef.trackers.EntityTracker.idNoneTracked,
                adris.altoclef.trackers.EntityTracker.idBlacklisted,
                adris.altoclef.trackers.EntityTracker.idReturned,
                adris.altoclef.tasks.ResourceTask.rtReached,
                adris.altoclef.tasks.ResourceTask.rtAvoided,
                adris.altoclef.tasks.ResourceTask.rtDropped,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalk,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkMoved,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkCloser,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkAimed,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkLeased,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkYawKept,
                adris.altoclef.tasks.movement.GetToEntityTask.entityCloseWalkRetarget,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkAbove,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkOnTop,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBeside,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow1,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow2,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkBelow3,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkJumped,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkSneakReleased,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkLeaseCleared,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkDeepDeclined,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkFwdKept,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkFwdLost,
                adris.altoclef.tasks.movement.GetToEntityTask.closeWalkKeysKept,
                kaptainwutax.tungsten.path.PathExecutor.breakOccluderQueued,
                kaptainwutax.tungsten.path.PathExecutor.breakOccludedUnclearable,
                kaptainwutax.tungsten.path.PathExecutor.ownCellPlaceAsPillar,
                kaptainwutax.tungsten.path.PathExecutor.navResumeSkipped,
                kaptainwutax.tungsten.path.PathExecutor.breakBudgetSized);
    }

    public int critHits() { return kaptainwutax.tungsten.combat.TriggerBot.lifetimeCrits; }
    public int totalHits() { return kaptainwutax.tungsten.combat.TriggerBot.lifetimeHits; }

    /**
     * How many separate blows the bot has TAKEN this run -- one per hurt onset, not per tick.
     *
     * <p>Exists because the bench cannot classify a fall without it. The runner samples once a
     * second (scenario.py:450) and asks for {@code hurtTime}, which lasts 10 ticks -- half a
     * second. A blow whose whole hurt window falls between two samples is invisible, and the
     * fall it caused is then recorded as "SELF (walked off)" because no hit was seen. Roughly
     * half of knockback falls can be mislabelled that way, and "self-falls == 0" is a GATED
     * criterion on edge_duel while knockback falls are not gated at all.
     *
     * <p>A monotonic count cannot be missed by a slow poll: the sampler compares the value
     * against the one it read a moment ago, and any increase means a blow landed in between,
     * whenever inside that second it actually happened.
     *
     * <p>This does NOT relax the criterion -- both kinds of fall still count, and both are still
     * reported. It only decides which of the two a fall belongs to, using evidence that does not
     * depend on catching a 10-tick flag with a 20-tick sampler.
     */
    public int hitsTaken() { return kaptainwutax.tungsten.combat.VoidGuard.kbImpulseN; }

    /**
     * Eating, as counters: "eatStarts=N eatAborts=M". A start is a bite begun, an abort is a bite
     * broken off by an enemy while food was still needed. Many starts and few completed meals is
     * the eat-flee loop: bite, mob steps in, run, bite again.
     */
    /**
     * The last nether portal the bot used in each dimension: {"OVERWORLD": "x,y,z", "NETHER": ...}.
     * This is where the bot heads to change dimension before it considers building a portal. The
     * memory is lost on leaving the world; save it with this and give it back with
     * setLastNetherPortal after a rejoin.
     */
    public java.util.Map<String, String> getLastNetherPortals() {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        _mod.getMiscBlockTracker().snapshot().forEach((d, p) ->
                out.put(d.name(), p.getX() + "," + p.getY() + "," + p.getZ()));
        return out;
    }

    /**
     * Set the last used nether portal of a dimension ("OVERWORLD", "NETHER"); the bot goes there
     * to change dimension. Returns false for an unknown dimension name.
     */
    public boolean setLastNetherPortal(String dimension, int x, int y, int z) {
        try {
            _mod.getMiscBlockTracker().remember(adris.altoclef.util.Dimension.valueOf(dimension),
                    new net.minecraft.util.math.BlockPos(x, y, z));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * JSON object mapping dimensions to [chunkX, chunkZ] pairs already
     * considered by an exploration task. Save before disconnecting. Keys
     * are omitted when that dimension has no search history.
     */
    public String getExplorationHistory() {
        return onClientThread(() -> {
            Map<String, List<int[]>> out = new TreeMap<>();
            for (var dimension : adris.altoclef.util.Dimension.values()) {
                var cells = _mod.getChunkTracker().exploredChunks(dimension);
                if (!cells.isEmpty()) out.put(dimension.name(), cells.stream()
                        .sorted(Comparator.comparingInt((net.minecraft.util.math.ChunkPos p) -> p.x)
                                .thenComparingInt(p -> p.z))
                        .map(p -> new int[]{p.x, p.z}).toList());
            }
            return new com.google.gson.Gson().toJson(out);
        }, null);
    }

    /** The nether fortress this client has been to, "x,y,z", or "" when it knows none. */
    public String getFortress() {
        var pos = _mod.getChunkTracker().fortress();
        return pos == null ? "" : pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    /** Tell a restarted client where the fortress of this world is (from {@link #getFortress()}). */
    public boolean rememberFortress(int x, int y, int z) {
        if (!AltoClef.inGame()) return false;
        _mod.getChunkTracker().rememberFortress(new net.minecraft.util.math.BlockPos(x, y, z));
        return true;
    }

    /**
     * Merge a page of at most 256 saved chunk pairs after joining the same
     * world. Replaying a page is harmless. Returns false on an invalid page
     * or outside a world. This changes exploration goals only.
     */
    public boolean rememberExploredChunks(String dimension, List<?> pairs) {
        if (dimension == null || pairs == null || pairs.size() > 256) return false;
        try {
            var dim = adris.altoclef.util.Dimension.valueOf(dimension);
            var page = new HashSet<net.minecraft.util.math.ChunkPos>();
            for (var pair : pairs) {
                if (!(pair instanceof List<?> xy) || xy.size() != 2
                        || !(xy.get(0) instanceof Integer x) || !(xy.get(1) instanceof Integer z)
                        || x < -1875000 || x >= 1875000 || z < -1875000 || z >= 1875000) return false;
                page.add(new net.minecraft.util.math.ChunkPos(x, z));
            }
            return Boolean.TRUE.equals(onClientThread(() -> {
                if (!AltoClef.inGame()) return false;
                _mod.getChunkTracker().rememberExploration(dim, page);
                return true;
            }, false));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * Planned digs driven by FastNavigator: "navDig=runs/digMs/resumeMs" -- how many dig runs, the
     * total time spent mining, and the total time from "mining done" to the next leg starting.
     * resumeMs / runs is the pause after every dig.
     */
    public String digStats() {
        return "navDig=" + kaptainwutax.tungsten.task.FastNavigator.navDigN
                + "/" + kaptainwutax.tungsten.task.FastNavigator.navDigMsSum
                + "/" + kaptainwutax.tungsten.task.FastNavigator.navDigResumeMsSum;
    }

    /** The arrow dodge's physics search: searches run, searches that overruled the blind heading,
     *  searches with no safe candidate at all, candidates refused as unsafe, ticks the keys were driven. */
    public String dodgeStats() {
        return "searches=" + kaptainwutax.tungsten.task.ProjectileDodge.searches
                + " deviated=" + kaptainwutax.tungsten.task.ProjectileDodge.searchDeviated
                + " allUnsafe=" + kaptainwutax.tungsten.task.ProjectileDodge.searchAllUnsafe
                + " rejected=" + kaptainwutax.tungsten.task.ProjectileDodge.searchRejected
                + " jumped=" + kaptainwutax.tungsten.task.ProjectileDodge.searchJumped
                + " dodgeUnsafe=" + kaptainwutax.tungsten.task.ProjectileDodge.unsafeDropped
                + " drive=" + kaptainwutax.tungsten.task.ProjectileDodge.driveTicks
                + " lipHolds=" + kaptainwutax.tungsten.combat.LipHold.holds
                + " lipTicks=" + kaptainwutax.tungsten.combat.LipHold.holdTicks;
    }

    /** How many smelts the configured fuels in the pack can supply, including
     * fractional burn time. Use before committing to a batch. Fuel in a placed
     * station is separate. Returns -1 if the client is unavailable. */
    public double inventoryFuelSmelts() {
        return onClientThread(() -> MinecraftClient.getInstance().player == null ? -1.0
                : adris.altoclef.util.helpers.StorageHelper.calculateInventoryFuelCount(AltoClef.getInstance()), -1.0);
    }

    public String foodStats() {
        return "eatStarts=" + adris.altoclef.chains.FoodChain.eatStarts
                + " eatAborts=" + adris.altoclef.chains.FoodChain.eatAborts;
    }

    /**
     * Ticks spent fighting with a rim at the bot's back -- the knockback guard's exposure.
     *
     * <p>Reset per run, so it is a measurement rather than a lifetime tally (a counter that does
     * not reset was compared against one that did earlier tonight, and produced a confident and
     * completely wrong conclusion).
     *
     * <p>Read it on courses where the geometry is tight. On a 5x5 platform a centred fighter has
     * clear ground behind and the guard rarely fires; on a bridge the rim is always behind, and
     * the same guard could hold the bot in permanent retreat. The counter is what distinguishes
     * those two worlds, and it gates nothing -- a number that gates nothing cannot be gamed.
     */
    public int rimAtBackTicks() { return kaptainwutax.tungsten.combat.CombatController.rimAtBackTicks; }

    /** Ticks the flee threat spent inside melee reach (3.0) this run. See RunAwayTask.reachTicks. */
    public int fleeReachTicks() { return kaptainwutax.tungsten.task.RunAwayTask.reachTicks; }

    /** Ticks the flee threat spent within a stride of reach (3.0-4.5) this run. */
    public int fleeNearTicks() { return kaptainwutax.tungsten.task.RunAwayTask.nearTicks; }

    /** Of the in-reach ticks, how many had the bow drawn (sprint unavailable). */
    public int fleeReachDrawingTicks() { return kaptainwutax.tungsten.task.RunAwayTask.reachDrawingTicks; }

    /** Of the near-reach ticks, how many had the bow drawn. */
    public int fleeNearDrawingTicks() { return kaptainwutax.tungsten.task.RunAwayTask.nearDrawingTicks; }

    /** Of the in-reach ticks, how many were spent sprinting. */
    public int fleeReachSprintTicks() { return kaptainwutax.tungsten.task.RunAwayTask.reachSprintTicks; }

    /** Of the in-reach ticks, how many had the bot moving AWAY from the threat. */
    public int fleeReachAwayTicks() { return kaptainwutax.tungsten.task.RunAwayTask.reachAwayTicks; }

    /**
     * Ticks this run in which the bow owned the camera -- the whole shot, aiming included.
     *
     * <p>The number that decides whether a flee may ever turn. BowShooter.tick is gated on
     * {@code active}, not on {@code drawing}, and it drives the look pipeline at the target every
     * tick it runs; its own comment calls this "the kiting cost". Two attempts to turn the flee
     * away from a closing threat failed because they were guarded on !isDrawing() and were
     * overwritten inside the aiming phase. Before widening that guard to !isActive(), this says
     * whether such a guard would leave the flee any ticks at all.
     */
    public int bowFacingTicks() { return kaptainwutax.tungsten.task.BowShooter.getFacingTicks(); }

    /**
     * Ticks this run in which the flee actually DROVE the player, versus ticks it chose to hold.
     *
     * <p>The question four failed fixes pointed at: the exposure profile barely moved whatever I
     * changed about HOW the flee drives (27% moving away, 3-5% sprinting, across two camera
     * guards, a rotation route and the hold's standstill). If the flee only owns a fraction of the
     * 1200-tick course, no change to its driving can matter, and that would explain four flat
     * results in a row far better than any property of the driving itself.
     */
    public int fleeDriveTicks() { return kaptainwutax.tungsten.task.RunAwayTask.fleeDriveTicks; }

    /** Ticks the flee spent holding position instead of driving. */
    public int fleeHeldTicks() { return kaptainwutax.tungsten.task.RunAwayTask.fleeHeld; }

    /** Ticks the flee declined because no flee order was active. */
    public int fleeIdleInactive() { return kaptainwutax.tungsten.task.RunAwayTask.fleeIdleInactive; }

    /** Ticks the flee declined because the threat could not be resolved (gone or out of view). */
    public int fleeIdleNoThreat() { return kaptainwutax.tungsten.task.RunAwayTask.fleeIdleNoThreat; }

    /** Client ticks seen this run -- the denominator every flee share must be divided by. */
    public int fleeClientTicks() { return kaptainwutax.tungsten.task.RunAwayTask.clientTicks; }

    /** Ticks with a threat within 5 blocks. */
    public int fleeNearThreatTicks() { return kaptainwutax.tungsten.task.RunAwayTask.nearThreatTicks; }

    /** Of those, ticks the bot was motionless (speed &lt; 0.02) -- standing, measured not inferred. */
    public int fleeStillNearThreat() { return kaptainwutax.tungsten.task.RunAwayTask.stillNearThreatTicks; }

    /** Motionless ticks attributed: executor running / search in flight / nobody driving. */
    public int fleeStillExecutor() { return kaptainwutax.tungsten.task.RunAwayTask.stillExecutorTicks; }
    public int fleeStillSearch()   { return kaptainwutax.tungsten.task.RunAwayTask.stillSearchTicks; }
    public int fleeStillNobody()   { return kaptainwutax.tungsten.task.RunAwayTask.stillNobodyTicks; }
    /** Of the nobody-ticks, how many had a MovementQueue claiming the tick without moving. */
    public int fleeStillMoveQueue() { return kaptainwutax.tungsten.task.RunAwayTask.stillMoveQueueTicks; }

    /** Of the nobody-ticks, how many had a movement key held -- collision if high, key-clearing if 0. */
    public int fleeStillKeysDown() { return kaptainwutax.tungsten.task.RunAwayTask.stillKeysDownTicks; }

    /** Of the stalled keys-down ticks, how many had the threat in body contact (&lt;1.5 blocks). */
    public int fleeStillTouching() { return kaptainwutax.tungsten.task.RunAwayTask.stillTouchingThreatTicks; }

    /** Largest distance from arena centre seen at a stalled tick, in tenths of a block. */
    public int fleeStillMaxRadius() { return kaptainwutax.tungsten.task.RunAwayTask.stillMaxRadius; }
    /** Sum of those distances, for a mean. */
    public int fleeStillRadiusSum() { return kaptainwutax.tungsten.task.RunAwayTask.stillRadiusSum; }

    /** Stalled ticks seen after VoidGuard, and how many still had a movement key held then. */
    public int fleeStalledAfterGuard() { return kaptainwutax.tungsten.task.RunAwayTask.stalledSeenAfterGuard; }
    public int fleeKeysAfterGuard()    { return kaptainwutax.tungsten.task.RunAwayTask.keysDownAfterGuardTicks; }

    /** Blows the bot has TAKEN this run, and the total damage of them. */
    public int dwHits()      { return kaptainwutax.tungsten.combat.DamageWatch.hits; }
    public double dwDamage() { return kaptainwutax.tungsten.combat.DamageWatch.damage; }

    /** Distance to the threat when blows landed: max, sum and count, in hundredths of a block. */
    public int hitDistMax() { return kaptainwutax.tungsten.task.RunAwayTask.hitDistMax; }
    public int hitDistSum() { return kaptainwutax.tungsten.task.RunAwayTask.hitDistSum; }
    public int hitDistN()   { return kaptainwutax.tungsten.task.RunAwayTask.hitDistN; }

    /** Of the flee's driving ticks, how many were spent sprinting. */
    public int fleeSprintTicks() { return kaptainwutax.tungsten.task.RunAwayTask.fleeSprintTicks; }
    /** Ticks spent hugging the rim -- accumulates, so it can judge a metre of clearance. */
    public int fleeAtRimTicks() { return kaptainwutax.tungsten.task.RunAwayTask.fleeAtRimTicks; }

    /**
     * The reach band the mod counts exposure at, so the bench does not have to restate it.
     *
     * <p>This constant drifted between mod and harness TWICE tonight -- 3.0 against 3.6, then 3.6
     * against 5.5 -- each time because one side was corrected and the other was not, and both
     * print on the same line under the same word. Care at the moment of editing prevented neither.
     * A value duplicated across two repositories of truth will drift; one that is read cannot.
     */
    public double fleeReachBand() { return kaptainwutax.tungsten.task.RunAwayTask.REACH_BAND; }

    /** Of the flee's non-sprinting drive ticks: with a shot running, and without one. */
    public int fleeNoSprintBow()   { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintBowTicks; }
    public int fleeNoSprintOther() { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintOtherTicks; }
    /** Of those, how many were mid-turn (not yet facing away enough for vanilla to sprint). */
    public int fleeNoSprintTurning() { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintTurningTicks; }
    /** Facing away with the key down while vanilla refuses, and how many of those were hungry. */
    public int fleeNoSprintUnexplained() { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintUnexplained; }
    public int fleeNoSprintHungry()      { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintHungryTicks; }
    /** Of the refused ticks, how many had sneak held (sneak cancels sprint). */
    public int fleeNoSprintSneak()       { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintSneakTicks; }
    /** Of the refused ticks, how many had a horizontal collision. */
    public int fleeNoSprintCollide()     { return kaptainwutax.tungsten.task.RunAwayTask.fleeNoSprintCollideTicks; }
    /** Of those collisions: how many touched the chaser, and the furthest radius one happened at. */
    public int fleeCollideThreat()       { return kaptainwutax.tungsten.task.RunAwayTask.fleeCollideWithThreatTicks; }
    public int fleeCollideMaxRadius()    { return kaptainwutax.tungsten.task.RunAwayTask.fleeCollideMaxRadius; }

    /** Arm the tick-rate Y probe: records the lowest and highest Y until stopped. Sampling
     *  position over rcon gives about three points a second and walks past the apex of a
     *  bounce — measured -59.85 that way where the tick trace says -55.4. */
    public void probeYStart() { kaptainwutax.tungsten.task.SlimeBounceTask.probeStart(); }
    public void probeYStop() { kaptainwutax.tungsten.task.SlimeBounceTask.probeStop(); }
    public double probeYMin() { return kaptainwutax.tungsten.task.SlimeBounceTask.probeMin(); }
    public double probeYMax() { return kaptainwutax.tungsten.task.SlimeBounceTask.probeMax(); }

    /** Crossings STARTED — separates "never triggered" from "ran but bounced zero times". */
    public int slimeStarts() { return kaptainwutax.tungsten.task.SlimeBounceTask.starts; }

    /** Bounces counted in the last/current crossing — non-zero means the task really ran. */
    public int slimeBounces() { return kaptainwutax.tungsten.task.SlimeBounceTask.getBounces(); }

    /** Rungs gained in the last or current pillar, including climbing. Check inventory for block use. */
    public int pillarPlaced() { return kaptainwutax.tungsten.task.PillarTask.getPlaced(); }

    // Movement lever for the cognitive agent — the keystone that ties perception
    // (getGameState) to action. Fire-and-poll: gotoXYZ() then pathStatus() until
    // arrived. This is also how the agent repositions to reach far fillSelection
    // cells. Server-agnostic (pure coords), single-source (wraps the existing
    // goto command through the configured prefix).
    private int[] _gotoGoal = null;

    /** Navigate to a world coordinate via the TUNGSTEN physics pathfinder (the
     *  project's unified pather — walks/parkours/bridges on the movement model).
     *  Returns immediately; poll pathStatus() until arrived. The agent can also
     *  drive tungsten directly (ChatMessage(prefix+"goto x y z"), bridgeTo) or
     *  use altoclef @goto for the baritone/shredder navigator — this lever is
     *  the clean default. Server-agnostic (pure coords). */
    /** The FEET cell for a requested cell, by the navigator's own convention (baritone
     *  IPlayerContext.playerFeet, RotationHelper.playerFeet): standing ON a slab puts the feet in the
     *  cell above the slab. So a requested cell that holds something to stand on (a slab, the
     *  floor) with free space above it means "stand on it": the cell above. An open cell is kept.
     *  Measured: gotoCell on a bottom slab's own cell stood on the slab (y+0.5) and never arrived,
     *  because the feet cell is the one above. */
    private static net.minecraft.util.math.BlockPos standCell(net.minecraft.world.World w,
                                                              net.minecraft.util.math.BlockPos c) {
        if (w == null) return c;
        var shape = w.getBlockState(c).getCollisionShape(w, c);
        if (shape.isEmpty()) return c;                                   // open cell: already a feet cell
        if (!w.getBlockState(c.up()).getCollisionShape(w, c.up()).isEmpty()) return c;   // nothing to stand in above
        // Where the feet would be standing on it, counted exactly as playerFeet counts: floor(y + 0.1251),
        // one up if that cell holds a slab. A carpet (1/16 high) keeps its own cell -- the first
        // version moved every cell with any collision up one, so a carpet goal read y+1 and the
        // route never matched (live, Ships: carpet at y35 normalized to 36, zero movement).
        double feetY = c.getY() + shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
        var feet = net.minecraft.util.math.BlockPos.ofFloored(c.getX() + 0.5, feetY + 0.1251, c.getZ() + 0.5);
        if (w.getBlockState(feet).getBlock() instanceof net.minecraft.block.SlabBlock) feet = feet.up();
        return feet;
    }

    /** True while _gotoGoal came from gotoCell (arrival = standing in the cell), false for gotoXYZ. */
    private volatile boolean _gotoExact = false;

    /** Walk until standing IN block cell (x,y,z) -- the feet cell, slab-aware, body settled --
     *  rather than gotoXYZ's "within 2 blocks". For a counter, a generator, a spot to place from.
     *  Same engine and movement as gotoXYZ (FastNavigator, exact-cell goal; baritone GoalBlock).
     *  Returns immediately; poll pathStatus until arrived (= inCell, settled and the navigator done; a partial route
     *  never counts). The goal is the FEET cell, the one the body stands IN: a requested cell that
     *  holds something to stand on (a slab, the floor) with free space above is normalized to the
     *  cell above it (standCell). The reply carries requested, goal and normalized. */
    public Map<String, Object> gotoCell(int x, int y, int z) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            if (MinecraftClient.getInstance().player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            var cell = standCell(MinecraftClient.getInstance().world, new net.minecraft.util.math.BlockPos(x, y, z));
            _gotoGoal = new int[]{cell.getX(), cell.getY(), cell.getZ()};
            _gotoExact = true;
            kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.stop.set(false);
            kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR.stop = false;
            kaptainwutax.tungsten.task.FastNavigator.startExact(cell);
            out.put("ok", true);
            out.put("requested", x + "," + y + "," + z);
            out.put("goal", cell.getX() + "," + cell.getY() + "," + cell.getZ());
            out.put("normalized", cell.getY() != y);
            out.put("exact", true);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    public Map<String, Object> gotoXYZ(int x, int y, int z) {
        _gotoGoal = new int[]{x, y, z};
        _gotoExact = false;
        String p = kaptainwutax.tungsten.TungstenMod.getCommandPrefix();
        ChatMessage(p + "goto " + x + " " + y + " " + z);   // tungsten intercepts chat send
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("goal", x + "," + y + "," + z);
        return out;
    }

    /** How a moving goto target was served: goals moved on a live route (retargets), legs swapped
     *  onto the new point (swaps), retargets that waited for another engine (deferred), goals that
     *  were not plain points (refused), plus the navigator's plan counters. One line, key=value. */
    public String navRetargetStats() {
        return "retargets=" + kaptainwutax.tungsten.task.FastNavigator.navRetargets
                + " swaps=" + kaptainwutax.tungsten.task.FastNavigator.navRetargetSwaps
                + " deferred=" + kaptainwutax.tungsten.task.FastNavigator.navRetargetDeferred
                + " refused=" + kaptainwutax.tungsten.task.FastNavigator.navRetargetRefused
                + " plansApplied=" + kaptainwutax.tungsten.task.FastNavigator.navPlansApplied
                + " plansDiscarded=" + kaptainwutax.tungsten.task.FastNavigator.navPlansDiscarded
                + " driftAborts=" + kaptainwutax.tungsten.agent.Agent.driftAborts
                + " driftAbortsAtStart=" + kaptainwutax.tungsten.agent.Agent.driftAbortsAtStart
                + " staleRootDropped=" + kaptainwutax.tungsten.path.PathExecutor.staleRootDropped
                + " lateResultDropped=" + kaptainwutax.tungsten.path.PathFinder.lateResultDropped;
    }

    /** Follow a player by name with the engine built for MOVING targets -- the same one as the
     *  in-game @follow command (altoclef FollowPlayerTask -> tungsten FollowEntityTask: live
     *  re-aim at the player's current position, block-route fallback, re-plan hysteresis,
     *  re-discovery after a teleport or unload). Holds within {@code radius} blocks (<= 0: 2.0).
     *  Movement only: it never attacks. Runs until followStop() or another task replaces it;
     *  poll followStatus(). Use this rather than calling gotoXYZ on a player's position over
     *  and over. */
    public Map<String, Object> followPlayer(String name, double radius) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            if (MinecraftClient.getInstance().player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (name == null || name.isBlank()) { out.put("ok", false); out.put("reason", "no name"); return out; }
            double r = radius > 0 ? radius : 2.0;
            _mod.runUserTask(new adris.altoclef.tasks.movement.FollowPlayerTask(name, r));
            out.put("ok", true);
            out.put("target", name);
            out.put("radius", r);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /**
     * Track a loaded non-player entity by the id returned by getEntitiesInfo.
     * Stops on unloading, removal or a world change. Poll followStatus or use
     * followStop. A non-positive radius selects two blocks. Returns ok and the
     * accepted id and radius, or a reason when the target cannot be followed.
     */
    public Map<String, Object> followEntity(int id, double radius) {
        return onClientThread(() -> {
            var mc = MinecraftClient.getInstance();
            if (mc.world == null || mc.player == null) return Map.of("ok", false, "reason", "not in game");
            if (!Double.isFinite(radius)) return Map.of("ok", false, "reason", "invalid radius");
            var target = mc.world.getEntityById(id);
            if (target == null || !target.isAlive() || target.isRemoved())
                return Map.of("ok", false, "reason", "entity unavailable");
            if (target instanceof PlayerEntity)
                return Map.of("ok", false, "reason", "use followPlayer for players");
            double r = radius > 0 ? radius : 2.0;
            _mod.runUserTask(new adris.altoclef.tasks.movement.FollowLoadedEntityTask(target, r));
            return Map.<String, Object>of("ok", true, "id", id, "radius", r);
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Report active, target, radius, seen and distance in blocks (-1 if unseen).
     * Direct entity tracking also reports the loaded target id. */
    public Map<String, Object> followStatus() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            if (_mod.getUserTaskChain() != null && _mod.getUserTaskChain().getCurrentTask()
                    instanceof adris.altoclef.tasks.movement.FollowLoadedEntityTask task) {
                var entity = task.getTarget();
                var player = MinecraftClient.getInstance().player;
                boolean seen = player != null && !task.isFinished();
                out.put("active", task.ownsFollow());
                out.put("id", entity.getId());
                out.put("target", entity.getName().getString());
                out.put("radius", task.getRadius());
                out.put("seen", seen);
                out.put("distance", seen ? player.distanceTo(entity) : -1.0);
                return out;
            }
            boolean on = kaptainwutax.tungsten.task.FollowPlayerTask.isActive();
            String target = kaptainwutax.tungsten.task.FollowPlayerTask.getTargetName();
            out.put("active", on);
            out.put("target", target);
            out.put("radius", kaptainwutax.tungsten.task.FollowPlayerTask.getFollowRadius());
            double dist = -1;
            var mc = MinecraftClient.getInstance();
            if (target != null && mc.world != null && mc.player != null) {
                for (var p : mc.world.getPlayers()) {
                    if (p.getName().getString().equalsIgnoreCase(target)) {
                        dist = mc.player.distanceTo(p);
                        break;
                    }
                }
            }
            out.put("seen", dist >= 0);
            out.put("distance", dist);
            return out;
        }, Map.of("active", false, "reason", "client thread timeout"));
    }

    /** Stop following (the user task and the tungsten follow engine). */
    public Map<String, Object> followStop() {
        return onClientThread(() -> {
            var chain = _mod.getUserTaskChain();
            if (chain != null && (chain.getCurrentTask() instanceof adris.altoclef.tasks.movement.FollowPlayerTask
                    || chain.getCurrentTask() instanceof adris.altoclef.tasks.movement.FollowLoadedEntityTask)) {
                chain.cancel(_mod);
            }
            if (kaptainwutax.tungsten.task.FollowPlayerTask.isActive()) {
                kaptainwutax.tungsten.task.FollowPlayerTask.stop();
            }
            Map<String, Object> out = new HashMap<>();
            out.put("ok", true);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Read-only: the last plan the navigator applied -- goal, end, complete, and its waypoints as
     *  "x,y,z" with "+phys" / "+break" / "+place" flags (capped at 128), plus how the route ended
     *  (outcome, as in pathStatus). For explaining a route after the fact. */
    public Map<String, Object> getLastPlan() {
        Map<String, Object> out = new HashMap<>();
        var g = kaptainwutax.tungsten.task.FastNavigator.lastPlanGoal;
        var e = kaptainwutax.tungsten.task.FastNavigator.lastPlanEnd;
        String oc = kaptainwutax.tungsten.task.FastNavigator.lastOutcome;
        out.put("ok", true);
        out.put("goal", g == null ? "none" : g.getX() + "," + g.getY() + "," + g.getZ());
        out.put("end", e == null ? "none" : e.getX() + "," + e.getY() + "," + e.getZ());
        out.put("complete", kaptainwutax.tungsten.task.FastNavigator.lastPlanComplete);
        out.put("cells", new ArrayList<>(kaptainwutax.tungsten.task.FastNavigator.lastPlanCells));
        out.put("outcome", kaptainwutax.tungsten.task.FastNavigator.isActive() ? "running" : oc == null ? "none" : oc);
        return out;
    }

    /**
     * Read-only: every follow / flee / combat intent the mod is carrying now. legacyAttack and
     * legacyAvoid = names marked by attackPlayer / avoidPlayer whose 30 s timer has not run out
     * (MobDefenseChain acts on them); punk* = the tungsten combat engine (punk/punkAny); follow* =
     * the tungsten follow engine (followPlayer); userTask = the running altoclef user task or null;
     * taskChain = the chain driving the bot this tick or null. Navigation is in pathStatus.
     */
    public Map<String, Object> getIntentStatus() {
        return onClientThread(this::intentStatusOnClientThread,
                Map.of("ok", false, "reason", "client thread timeout"));
    }

    private Map<String, Object> intentStatusOnClientThread() {
        Map<String, Object> out = new HashMap<>();
        boolean inGame = AltoClef.inGame();
        var tt = inGame ? _mod.getDamageTracker().getThreatTable() : null;
        out.put("ok", true);
        out.put("legacyAttack", tt == null ? List.of() : tt.activeIntents(true));
        out.put("legacyAvoid", tt == null ? List.of() : tt.activeIntents(false));
        out.put("punkActive", kaptainwutax.tungsten.task.PunkPlayerTask.isActive());
        out.put("punkTarget", kaptainwutax.tungsten.task.PunkPlayerTask.getTargetName());
        out.put("followActive", kaptainwutax.tungsten.task.FollowPlayerTask.isActive());
        out.put("followTarget", kaptainwutax.tungsten.task.FollowPlayerTask.getTargetName());
        var ut = _mod.getUserTaskChain() == null ? null : _mod.getUserTaskChain().getCurrentTask();
        out.put("userTask", ut == null ? null : ut.toString());
        var chain = _mod.getTaskRunner() == null ? null : _mod.getTaskRunner().getCurrentTaskChain();
        out.put("taskChain", chain == null ? null : chain.getClass().getSimpleName());
        return out;
    }

    /**
     * Drop every follow / flee / combat intent, and nothing else: attackPlayer / avoidPlayer marks
     * expire now (ThreatTable.forget, the existing clear), the tungsten combat engine stops
     * (punkStop), the follow engines stop (followStop). Does NOT touch navigation or other tasks --
     * stopPathing stays the way to stop those, unchanged. Returns {ok, before, after}, both
     * getIntentStatus snapshots taken on this tick; read getIntentStatus again later to confirm
     * nothing re-armed (MobDefenseChain sees the cleared marks on its next tick).
     */
    public Map<String, Object> stopIntents() {
        return onClientThread(() -> {
            Map<String, Object> before = intentStatusOnClientThread();
            if (AltoClef.inGame()) _mod.getDamageTracker().getThreatTable().forget();
            kaptainwutax.tungsten.task.PunkPlayerTask.stop();
            kaptainwutax.tungsten.task.FollowPlayerTask.stop();
            if (_mod.getUserTaskChain() != null
                    && _mod.getUserTaskChain().getCurrentTask() instanceof adris.altoclef.tasks.movement.FollowPlayerTask) {
                _mod.getUserTaskChain().cancel(_mod);
            }
            Map<String, Object> out = new HashMap<>();
            out.put("ok", true);
            out.put("before", before);
            out.put("after", intentStatusOnClientThread());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Navigate toward a FAR target with a RECEDING HORIZON — never asks the
     *  pathfinder for the whole route (huge goals freeze the search). Picks a
     *  waypoint at most `horizon` blocks toward the target and gotos it. The
     *  agent loops: gotoFar → pathStatus (until arrived) → gotoFar … until
     *  finalSegment=true. Each call advances one segment; the intermediate hops
     *  keep the current Y (only the final segment aims at the real Y). This is
     *  the "roughly get there, refine as you approach" lever (server-agnostic). */
    public Map<String, Object> gotoFar(int x, int y, int z, int horizon) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var me = MinecraftClient.getInstance().player;
            if (me == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            int h = Math.max(4, horizon);
            double dx = x + 0.5 - me.getX(), dz = z + 0.5 - me.getZ();
            double horiz = Math.sqrt(dx * dx + dz * dz);
            int wx, wy, wz;
            boolean finalSeg;
            if (horiz <= h) {
                wx = x; wy = y; wz = z; finalSeg = true;                 // last hop → real target
            } else {
                double f = h / horiz;
                wx = (int) Math.round(me.getX() + dx * f);
                wz = (int) Math.round(me.getZ() + dz * f);
                wy = (int) Math.round(me.getY());                        // stay near current Y mid-route
                finalSeg = false;
            }
            gotoXYZ(wx, wy, wz);                                         // issue this segment via tungsten
            out.put("ok", true);
            out.put("waypoint", wx + "," + wy + "," + wz);
            out.put("finalSegment", finalSeg);
            out.put("remainingDist", String.format("%.1f", horiz));
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Client performance snapshot — the number you need before and after any
     *  perf work: {fps, renderers, pathfinderActive, executorRunning, walker,
     *  combatActive}. `renderers` is how many render objects tungsten is
     *  currently drawing (paths, plans, trajectories); on a software renderer
     *  that count is the single biggest FPS lever, so a measurement that does
     *  not report it cannot tell "the mod is slow" from "llvmpipe is slow".
     *  Sample it with visualisation ON and OFF to separate the two. */
    public Map<String, Object> getPerfStats() {
        Map<String, Object> out = new HashMap<>();
        try {
            var mc = MinecraftClient.getInstance();
            out.put("fps", mc.getCurrentFps());
            int renderers = kaptainwutax.tungsten.TungstenModRenderContainer.RENDERERS.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.BLOCK_PATH_RENDERER.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.RUNNING_PATH_RENDERER.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.COMBAT_TRAJECTORY.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.BREAK_PLAN.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.PLACE_PLAN.size()
                    + kaptainwutax.tungsten.TungstenModRenderContainer.SELECTION.size();
            out.put("renderers", renderers);
            out.put("renderVisualization",
                    kaptainwutax.tungsten.TungstenConfig.get().renderVisualization);
            out.put("pathfinderActive",
                    kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.active.get());
            out.put("blockSearchActive",
                    kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockSpacePathFinder.active);
            out.put("executorRunning",
                    kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR != null
                            && kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR.isRunning());
            out.put("walkerRunning", kaptainwutax.tungsten.task.BlockPathWalker.isRunning());
            out.put("combatActive", kaptainwutax.tungsten.task.PunkPlayerTask.isActive());
            out.put("ok", true);
        } catch (Throwable e) {
            out.put("ok", false);
            out.put("error", String.valueOf(e.getMessage()));
        }
        return out;
    }

    /** Respawn after death: close the death screen and send the respawn request.
     *  Returns true if the request went out. autoRespawn normally handles this,
     *  but a bot that dies with no task running (or on a server where the death
     *  screen sticks) stays a corpse forever — a whole 3-minute stand run was
     *  spent measuring a dead body lying on the ground. Safe to call when alive
     *  (no-op). */
    public boolean respawnPlayer() {
        return Boolean.TRUE.equals(onClientThread(() -> {
            var client = MinecraftClient.getInstance();
            if (client.player == null) return false;
            if (client.player.getHealth() > 0 && client.currentScreen == null) return false;
            if (client.currentScreen != null) client.setScreen(null);
            client.player.requestRespawn();
            return true;
        }, false));
    }

    /** Reset the WHOLE tungsten config to shipped defaults and persist it.
     *  tungsten.json is rewritten in full by every `;settings x y`, so any value
     *  saved once shadows new shipped defaults forever — stands silently ran
     *  months-old combat tuning with visualisation OFF. Call this at the start of
     *  a test run (or after experimenting) to get a known-clean state, then pin
     *  only what the scenario needs. Returns the visualisation + combat-aim values
     *  that are live afterwards. */
    public Map<String, Object> resetTungstenConfig() {
        Map<String, Object> out = new HashMap<>();
        try {
            kaptainwutax.tungsten.TungstenConfig.resetToDefaults();
            var c = kaptainwutax.tungsten.TungstenConfig.get();
            out.put("ok", true);
            out.put("renderVisualization", c.renderVisualization);
            out.put("renderPathMoves", c.renderPathMoves);
            out.put("renderCombat", c.renderCombat);
            out.put("combatWindMouseMaxStep", c.combatWindMouseMaxStep);
            out.put("combatWindMouseGravity", c.combatWindMouseGravity);
        } catch (Exception e) {
            out.put("ok", false);
            out.put("error", String.valueOf(e.getMessage()));
        }
        return out;
    }

    /** Drop-in-swap toggle (goal 13.1): route altoclef/shredder navigation through
     *  tungsten's physics executor. On = useTungsten (delegate flat segments) +
     *  experimentalPathfinding (also ascend/descend). With it on, @goto/@get/
     *  @gamer paths hand qualifying segments to tungsten. Returns the flags. */
    public Map<String, Object> setTungstenPathing(boolean on) {
        Map<String, Object> out = new HashMap<>();
        try {
            // G-0: useTungsten / experimentalPathfinding were switches on the DELETED engine
            // that told it to delegate segments to tungsten. With nothing left to delegate
            // FROM, the flag that matters is the one below -- tungsten is simply primary.
            adris.altoclef.util.helpers.TungstenHelper.setPrimary(on); // route altoclef goals straight to tungsten
            // Couple smartMoves: tungsten-primary NEEDS the SmartMoves neighbour generation
            // (parkour/jump-up moves) to climb terrain. Without it, @goto+primary follows a
            // grid-BFS stub that can't route staircases/steep climbs (terrain_test A/B FAIL
            // -> PASS once smartMoves is on). They belong together for altoclef nav.
            kaptainwutax.tungsten.TungstenConfig.get().smartMoves = on;
            out.put("ok", true);
            out.put("tungstenPrimary", adris.altoclef.util.helpers.TungstenHelper.isPrimary());
            out.put("smartMoves", kaptainwutax.tungsten.TungstenConfig.get().smartMoves);
        } catch (Exception e) { out.put("ok", false); out.put("reason", e.getMessage()); }
        return out;
    }

    /** EXPERIMENTAL (#1.6.1): toggle tungsten-native SmartMoves block-space neighbour
     *  generation (Traverse/Ascend/Descend/Parkour) vs the blind r=8 scan. Returns the
     *  new state. Default off — for terrain-routing tests / the search rework. */
    public Map<String, Object> setTungstenSmartMoves(boolean on) {
        Map<String, Object> out = new HashMap<>();
        try {
            kaptainwutax.tungsten.TungstenConfig.get().smartMoves = on;
            out.put("ok", true);
            out.put("smartMoves", kaptainwutax.tungsten.TungstenConfig.get().smartMoves);
        } catch (Exception e) { out.put("ok", false); out.put("reason", e.getMessage()); }
        return out;
    }

    /** Toggle the block-space pathfinder's plan-bridging move (place-as-a-move in the
     *  search — the mirror of break-through). Off by default; the executor still needs a
     *  block in hand to actually pave. Test lever for #46 core place-as-a-move. */
    public Map<String, Object> setTungstenPlanPlaceMoves(boolean on) {
        Map<String, Object> out = new HashMap<>();
        try {
            kaptainwutax.tungsten.TungstenConfig.get().planPlaceMoves = on;
            out.put("ok", true);
            out.put("planPlaceMoves", kaptainwutax.tungsten.TungstenConfig.get().planPlaceMoves);
        } catch (Exception e) { out.put("ok", false); out.put("reason", e.getMessage()); }
        return out;
    }

    /** Toggle the BlockPathWalker's per-tick white-box debug log (waypoint, dist, onGround,
     *  jump, playerYaw vs target yaw, velocity) to the chat buffer — used to understand a
     *  FAILING terrain climb mechanism-first. Off by default. */
    public Map<String, Object> setWalkerDebug(boolean on) {
        Map<String, Object> out = new HashMap<>();
        try {
            kaptainwutax.tungsten.task.BlockPathWalker.DEBUG = on;
            out.put("ok", true);
            out.put("walkerDebug", on);
        } catch (Exception e) { out.put("ok", false); out.put("reason", e.getMessage()); }
        return out;
    }

    /** Read the current pathing-delegation mode (goal 13). */
    /**
     * Read a TungstenConfig boolean back by NAME, so a pinned flag can be PROVEN to have landed.
     *
     * <p>⛔ WHY: the bench pins a flag by sending {@code ;settings NAME VALUE} and prints the line
     * it sent. That proves the command was SENT, not that it took effect -- and settings persist
     * in tungsten.json across runs, so a pin that quietly fails leaves the PREVIOUS arm's value in
     * place and both arms measure the same thing. Caught on the fall-guard A/B: a control run with
     * pathAvoidsFallDamage pinned false reported 1387 moves rejected by the guard, which is only
     * possible if the guard was on. Another control run in the same sweep read 0. An A/B whose
     * arms cannot be shown to differ is not a measurement.
     */
    public Map<String, Object> readFlag(String name) {
        try {
            java.lang.reflect.Field f = kaptainwutax.tungsten.TungstenConfig.class.getField(name);
            return Map.of("ok", true, "name", name,
                    "value", String.valueOf(f.get(kaptainwutax.tungsten.TungstenConfig.get())));
        } catch (Exception e) {
            return Map.of("ok", false, "name", name, "reason", String.valueOf(e.getMessage()));
        }
    }

    public Map<String, Object> pathingMode() {
        Map<String, Object> out = new HashMap<>();
        try {
            // G-0: the legacy settings object these read is gone; tungsten is primary
            // unconditionally, so the only live flags are the tungsten ones below.
            out.put("ok", true);
            out.put("tungstenPrimary", adris.altoclef.util.helpers.TungstenHelper.isPrimary());
        } catch (Exception e) { out.put("ok", false); out.put("reason", e.getMessage()); }
        return out;
    }

    /** Poll the current navigation: busy (still pathing/task running), current
     *  pos, distance to the last gotoXYZ goal, and arrived (within
     *  FastNavigator.ARRIVE_DIST). The agent loops gotoXYZ → pathStatus until
     *  arrived, then acts. */
    public Map<String, Object> pathStatus() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var me = MinecraftClient.getInstance().player;
            if (me == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            out.put("ok", true);
            out.put("busy", hasActiveTask());
            out.put("manualMs", adris.altoclef.util.agent.ElytraFlight.msSinceManual()); // the player steering by hand
            out.put("pos", String.format("%.1f,%.1f,%.1f", me.getX(), me.getY(), me.getZ()));
            if (_gotoGoal != null) {
                double dx = _gotoGoal[0] + 0.5 - me.getX(), dy = _gotoGoal[1] - me.getY(), dz = _gotoGoal[2] + 0.5 - me.getZ();
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                out.put("goal", _gotoGoal[0] + "," + _gotoGoal[1] + "," + _gotoGoal[2]);
                out.put("distance", String.format("%.1f", dist));
                // MUST match FastNavigator's own arrival threshold, not a separately-guessed
                // number. This used to hardcode 1.5 while FastNavigator arrives at <= 2.0 --
                // any goto that finished and stopped between 1.5 and 2.0 blocks out (a real,
                // reproduced case, not hypothetical) reported arrived=false forever afterward,
                // because nothing is driving the body any closer once the walker has stopped.
                out.put("arrived", dist <= kaptainwutax.tungsten.task.FastNavigator.ARRIVE_DIST);
                // Added 2026-11-26, the fields above unchanged. feetCell is the cell the body
                // stands IN (slab-aware, the navigator's own test); inCell compares it to the goal.
                net.minecraft.util.math.BlockPos feet =
                        kaptainwutax.tungsten.path.movements.RotationHelper.playerFeet(me);
                boolean inCell = feet.getX() == _gotoGoal[0] && feet.getY() == _gotoGoal[1]
                        && feet.getZ() == _gotoGoal[2];
                boolean settled = (me.isOnGround() || me.isClimbing())
                        && me.getVelocity().horizontalLengthSquared() < 0.005;
                out.put("exact", _gotoExact);
                out.put("feetCell", feet.getX() + "," + feet.getY() + "," + feet.getZ());
                out.put("inCell", inCell);
                out.put("settled", settled);
                // Not while the navigator is still driving: a route passing THROUGH the goal cell is
                // in it and slow for a tick at a step landing, and reported arrived mid-route (bench
                // carpet_to_platform: "arrived" at 0.9 s, then the body walked on into the next cell).
                // The navigator's own exact arrival also checks the coast, and then it stops.
                // ...and the navigator's own verdict is "arrived": a route it GAVE UP on also leaves it
                // inactive, and a body sliding through the goal cell at that moment read arrived=true
                // and was gone a second later (bench deck_to_ladder_mid, 2026-12-22).
                if (_gotoExact) out.put("arrived", inCell && settled
                        && !kaptainwutax.tungsten.task.FastNavigator.isActive()
                        && "arrived".equals(kaptainwutax.tungsten.task.FastNavigator.lastOutcome));
            }
            out.put("navActive", kaptainwutax.tungsten.task.FastNavigator.isActive());
            // How the last route ended: running / arrived / "unreachable: <why> at <cell>" / stopped /
            // none -- the navigator's own verdict, so a give-up is not read as a silent stall.
            String oc = kaptainwutax.tungsten.task.FastNavigator.lastOutcome;
            out.put("outcome", kaptainwutax.tungsten.task.FastNavigator.isActive() ? "running"
                    : oc == null ? "none" : oc);
            // stopped: nothing of tungsten can move the body any more -- navigator, walker, executor
            // and the physics search all idle. After stopPathing, navActive/walker/executor drop at
            // once (the stop runs on the client thread); the physics search thread notices its stop
            // flag on its next loop, which can take a few hundred ms under load. Wait on stopped.
            boolean pfActive = kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER.active.get();
            boolean walking = kaptainwutax.tungsten.task.BlockPathWalker.isRunning();
            boolean executing = kaptainwutax.tungsten.TungstenModDataContainer.isExecutorRunning();
            out.put("pathfinderActive", pfActive);
            out.put("walker", walking);
            out.put("executor", executing);
            out.put("stopped", !kaptainwutax.tungsten.task.FastNavigator.isActive() && !walking
                    && !executing && !pfActive);
            var lpg = kaptainwutax.tungsten.task.FastNavigator.lastPlanGoal;
            var lpe = kaptainwutax.tungsten.task.FastNavigator.lastPlanEnd;
            if (lpg != null) {
                // Did the last plan REACH the goal, or end short of it in the open? endDistance is
                // how far that end is from the goal cell.
                out.put("lastPlanComplete", kaptainwutax.tungsten.task.FastNavigator.lastPlanComplete);
                if (lpe != null) {
                    out.put("lastPlanEnd", lpe.getX() + "," + lpe.getY() + "," + lpe.getZ());
                    out.put("lastPlanEndDistance", String.format(java.util.Locale.ROOT, "%.1f",
                            Math.sqrt(lpe.getSquaredDistance(lpg))));
                }
            }
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Cancel current navigation and tasks on the client thread, including
     *  tungsten's walker and any altoclef task, regardless of chat visibility. */
    public Map<String, Object> stopPathing() {
        return onClientThread(() -> {
            // Local navigation cancellation must not travel through chat: when
            // chat is hidden, ChatMessage is dropped and the walker keeps keys.
            kaptainwutax.tungsten.TungstenMod.stopNavigation();
            _mod.getCommandExecutor().executeWithPrefix("stop");
            _gotoGoal = null;
            return Map.<String, Object>of("ok", true);
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    // Combat targeting levers (tungsten PunkPlayerTask). The agent (brain) decides
    // WHO to hit; tungsten executes approach A* + aura. Distinct from altoclef's
    // threat-table (attackPlayer/avoidPlayer) — these drive the tungsten engine.

    /** Hunt one player by name via the tungsten combat engine (approach + aura). */
    public Map<String, Object> punk(String name) {
        net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                kaptainwutax.tungsten.task.PunkPlayerTask.start(name));
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true); out.put("target", name);
        return out;
    }

    /** Multi-target hunt: attack the NEAREST player in `allow` (empty = any),
     *  never hitting anyone in `avoid`. Re-targets automatically as the fight
     *  evolves. The agent picks the sets (brain); the mod executes. */
    public Map<String, Object> punkAny(java.util.List<String> allow, java.util.List<String> avoid) {
        net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                kaptainwutax.tungsten.task.PunkPlayerTask.startAny(allow, avoid));
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("allow", allow == null ? java.util.List.of() : allow);
        out.put("avoid", avoid == null ? java.util.List.of() : avoid);
        return out;
    }

    /** Update the avoid-list mid-fight (never hit these players). */
    public Map<String, Object> punkAvoid(java.util.List<String> avoid) {
        kaptainwutax.tungsten.task.PunkPlayerTask.setAvoid(avoid);
        return Map.of("ok", true);
    }

    /** Stop the tungsten combat engine. */
    public Map<String, Object> punkStop() {
        net.minecraft.client.MinecraftClient.getInstance().execute(
                kaptainwutax.tungsten.task.PunkPlayerTask::stop);
        return Map.of("ok", true);
    }

    /** Flee a player, keeping at least {@code distance} blocks (min 3). The mirror
     *  of punk: tungsten paths to the safest reachable point AWAY from the threat,
     *  re-planning as it chases, and never backs off into the void. Stops any punk
     *  in progress. The agent decides when to run; the mod keeps the distance. */
    public Map<String, Object> runAwayPlayer(String name, double distance) {
        net.minecraft.client.MinecraftClient.getInstance().execute(() ->
                kaptainwutax.tungsten.task.RunAwayTask.start(name, distance));
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true); out.put("threat", name); out.put("keepDistance", Math.max(3.0, distance));
        return out;
    }

    /** Stop fleeing. */
    public Map<String, Object> runAwayStop() {
        net.minecraft.client.MinecraftClient.getInstance().execute(
                kaptainwutax.tungsten.task.RunAwayTask::stop);
        return Map.of("ok", true);
    }

    /** Flee status: active + the threat currently tracked (null if none). */
    public Map<String, Object> runAwayStatus() {
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("active", kaptainwutax.tungsten.task.RunAwayTask.isActive());
        out.put("threat", kaptainwutax.tungsten.task.RunAwayTask.getCurrentThreat());
        return out;
    }

    /** Combat status: active + the player currently being fought (null if none). */
    public Map<String, Object> punkStatus() {
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("active", kaptainwutax.tungsten.task.PunkPlayerTask.isActive());
        out.put("target", kaptainwutax.tungsten.task.PunkPlayerTask.getCurrentTarget());
        return out;
    }

    /** #29 test lever: simulate a task that set a mine/combat aim and then DIED
     *  without clearing it (the root of the frozen-camera bug). Sets the WindMouse
     *  target ONCE to current facing + dyaw and does not refresh it. The aim must
     *  auto-release within STALE_MS; poll {@link #windMouseHasTarget()} to verify. */
    public Map<String, Object> pokeStaleAim(double dyaw) {
        net.minecraft.client.MinecraftClient.getInstance().execute(() -> {
            var p = net.minecraft.client.MinecraftClient.getInstance().player;
            if (p != null)
                kaptainwutax.tungsten.util.WindMouseRotation.INSTANCE.setTarget(
                        p.getYaw() + (float) dyaw, p.getPitch());
        });
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        return out;
    }

    /** Whether the WindMouse aim currently holds a target. Used to verify the
     *  stale-aim auto-release (#29): a target left by a dead task must clear itself. */
    public Map<String, Object> windMouseHasTarget() {
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("hasTarget", kaptainwutax.tungsten.util.WindMouseRotation.INSTANCE.hasTarget());
        return out;
    }

    // WorldEdit-like region selection + fill (TODO block 9). A lever for the
    // agent: select a region, then fill/clear it — the mod places/breaks via
    // the physics primitives; the agent repositions to reach far cells. No
    // server commands (works in survival). Server-agnostic (pure coordinates).
    private int[] _selMin = null, _selMax = null;

    /** Set the WorldEdit-like selection region (inclusive corners, any order). */
    public Map<String, Object> select(int x1, int y1, int z1, int x2, int y2, int z2) {
        _selMin = new int[]{Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2)};
        _selMax = new int[]{Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)};
        // visualize the selection box (gated by renderVisualization)
        try {
            kaptainwutax.tungsten.TungstenModRenderContainer.SELECTION.clear();
            kaptainwutax.tungsten.TungstenModRenderContainer.SELECTION.add(new kaptainwutax.tungsten.render.Cuboid(
                    new net.minecraft.util.math.Vec3d(_selMin[0], _selMin[1], _selMin[2]),
                    new net.minecraft.util.math.Vec3d(_selMax[0] - _selMin[0] + 1, _selMax[1] - _selMin[1] + 1, _selMax[2] - _selMin[2] + 1),
                    new kaptainwutax.tungsten.render.Color(255, 230, 60)));
        } catch (Exception ignored) {}
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("min", _selMin[0] + "," + _selMin[1] + "," + _selMin[2]);
        out.put("max", _selMax[0] + "," + _selMax[1] + "," + _selMax[2]);
        int vol = (_selMax[0] - _selMin[0] + 1) * (_selMax[1] - _selMin[1] + 1) * (_selMax[2] - _selMin[2] + 1);
        out.put("volume", vol);
        return out;
    }

    public Map<String, Object> clearSelection() {
        _selMin = _selMax = null;
        try { kaptainwutax.tungsten.TungstenModRenderContainer.SELECTION.clear(); } catch (Exception ignored) {}
        return Map.of("ok", true);
    }

    /** WorldEdit-like //set — place `blockName` at every empty cell of the
     *  selection currently within reach (bottom-up so each cell has support).
     *  The block must be in the hotbar. Returns filled / remaining / total so
     *  the agent knows to reposition and call again for out-of-reach cells. */
    public Map<String, Object> fillSelection(String blockName) {
        return fillCells(blockName, "//set", c -> true);
    }

    /** WorldEdit-like //walls — fill only the 4 VERTICAL walls of the selection
     *  (x==min/max or z==min/max), leaving floor, ceiling and interior open.
     *  A flat 1-high region becomes a perimeter ring. Good for fencing an area
     *  or a wall segment. Same reach + per-call cap semantics as fillSelection;
     *  the agent repositions for out-of-reach cells. (For a full 6-face shell,
     *  wall it then fillSelection the top/bottom layers.) */
    public Map<String, Object> wallsSelection(String blockName) {
        return fillCells(blockName, "//walls", c ->
                c[0] == _selMin[0] || c[0] == _selMax[0] ||
                c[2] == _selMin[2] || c[2] == _selMax[2]);
    }

    /** WorldEdit-like //hollow — the 6-face SHELL of the selection box (walls + floor +
     *  ceiling), interior left open. A cell is on the shell if it sits on any min/max face.
     *  Same reach + per-call cap + reposition semantics as fillSelection. */
    public Map<String, Object> hollowSelection(String blockName) {
        return fillCells(blockName, "//hollow", c ->
                c[0] == _selMin[0] || c[0] == _selMax[0] ||
                c[1] == _selMin[1] || c[1] == _selMax[1] ||
                c[2] == _selMin[2] || c[2] == _selMax[2]);
    }

    /** WorldEdit-like //cyl — the SOLID cylinder inscribed in the selection: every cell
     *  whose XZ position is inside the ellipse that fits the box (all Y layers). Radii come
     *  from the box half-extents, so a square selection gives a circle. */
    public Map<String, Object> cylSelection(String blockName) {
        return fillCells(blockName, "//cyl", c -> {
            double cx = (_selMin[0] + _selMax[0]) / 2.0, cz = (_selMin[2] + _selMax[2]) / 2.0;
            double rx = Math.max(0.5, (_selMax[0] - _selMin[0]) / 2.0 + 0.5);
            double rz = Math.max(0.5, (_selMax[2] - _selMin[2]) / 2.0 + 0.5);
            double dx = (c[0] - cx) / rx, dz = (c[2] - cz) / rz;
            return dx * dx + dz * dz <= 1.0;
        });
    }

    /** WorldEdit-like //sphere — the SOLID ellipsoid inscribed in the selection: every cell
     *  within the box's inscribed sphere/ellipsoid (radii = the 3 half-extents). */
    public Map<String, Object> sphereSelection(String blockName) {
        return fillCells(blockName, "//sphere", c -> {
            double cx = (_selMin[0] + _selMax[0]) / 2.0, cy = (_selMin[1] + _selMax[1]) / 2.0,
                   cz = (_selMin[2] + _selMax[2]) / 2.0;
            double rx = Math.max(0.5, (_selMax[0] - _selMin[0]) / 2.0 + 0.5);
            double ry = Math.max(0.5, (_selMax[1] - _selMin[1]) / 2.0 + 0.5);
            double rz = Math.max(0.5, (_selMax[2] - _selMin[2]) / 2.0 + 0.5);
            double dx = (c[0] - cx) / rx, dy = (c[1] - cy) / ry, dz = (c[2] - cz) / rz;
            return dx * dx + dy * dy + dz * dz <= 1.0;
        });
    }

    /** BREAK primitive: mine the given blocks (in reach) via the tungsten executor's break
     *  queue — the same drift-immune "mine without a physics leg" path @goto uses, so tool
     *  equip + gravity re-mine + BreakRules protection all apply. The bot must be within
     *  reach; out-of-reach blocks stay queued (reposition with gotoXYZ, poll mineStatus()).
     *  positions = list of [x,y,z]. Agent primitive for //replace, clearing, mineTo. */
    public Map<String, Object> mineBlocks(Object positionsObj) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            if (ex == null) { out.put("ok", false); out.put("reason", "no executor"); return out; }
            java.util.List<net.minecraft.util.math.BlockPos> queue = new java.util.ArrayList<>();
            // Take Object (py4j reflection wouldn't match a List<...> param) and coerce; py4j
            // also hands Python ints across as Java Long, so read them via Number.intValue().
            if (positionsObj instanceof java.util.List<?> positions) for (Object po : positions) {
                if (po instanceof java.util.List<?> p && p.size() >= 3) {
                    queue.add(new net.minecraft.util.math.BlockPos(
                            ((Number) p.get(0)).intValue(),
                            ((Number) p.get(1)).intValue(),
                            ((Number) p.get(2)).intValue()));
                }
            }
            if (queue.isEmpty()) { out.put("ok", false); out.put("reason", "no positions"); return out; }
            // Point the mining-resume at the bot itself so it doesn't wander to a stale goal.
            // getPos() (not getEntityPos()) — version-safe across 1.21.1..1.21.11 shared src.
            kaptainwutax.tungsten.TungstenMod.TARGET = mc.player.getPos();
            kaptainwutax.tungsten.TungstenMod.markGotoTarget();
            ex.setPath(new java.util.ArrayList<>());
            ex.startBreaking(queue);
            ex.stop = false;
            out.put("ok", true); out.put("queued", queue.size());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Agent primitive (2026-09-16): run altoclef's OWN DestroyBlockTask on an explicit block --
     *  the miner BeatMinecraftTask uses ("Block in range, mining..."), as opposed to
     *  {@link #mineBlocks}, which is tungsten's route-dig queue. Exists so a stall of THAT miner
     *  (the 00:12 crafting-table stare on the 2026-09-16 recording) can be reproduced from any
     *  position without steering the crosshair, which @mineblock needs and a cramped cave forbids. */
    public Map<String, Object> destroyBlockAt(int x, int y, int z) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            if (MinecraftClient.getInstance().player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            net.minecraft.util.math.BlockPos pos = new net.minecraft.util.math.BlockPos(x, y, z);
            _mod.runUserTask(new adris.altoclef.tasks.construction.DestroyBlockTask(pos));
            out.put("ok", true); out.put("pos", pos.toShortString());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Poll the break queue: {mining, remaining}. mining=false && remaining=0 -> done. */
    public Map<String, Object> mineStatus() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            int rem = (ex != null && ex.breakQueue != null) ? ex.breakQueue.size() : 0;
            out.put("ok", true);
            out.put("mining", rem > 0);
            out.put("remaining", rem);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Mine out the tungsten navigation SCAFFOLDING (pillar-up / bridge blocks it placed to
     *  reach a goal) — the "garbage" left around a build/route. Queues the recorded scaffold
     *  blocks TOP-DOWN into the break queue (so removing a support doesn't strand the bot) and
     *  clears the registry; poll mineStatus, reposition (gotoXYZ) for out-of-reach. Finite set,
     *  mined once each, no re-placing during cleanup -> cannot loop. Agent primitive; ;;cleanup. */
    public Map<String, Object> cleanupScaffold() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            if (ex == null) { out.put("ok", false); out.put("reason", "no executor"); return out; }
            java.util.List<net.minecraft.util.math.BlockPos> scaffold =
                    kaptainwutax.tungsten.util.ScaffoldRegistry.snapshotTopDown();
            if (scaffold.isEmpty()) { out.put("ok", true); out.put("queued", 0);
                out.put("reason", "no scaffold recorded"); return out; }
            kaptainwutax.tungsten.TungstenMod.TARGET = mc.player.getPos();
            kaptainwutax.tungsten.TungstenMod.markGotoTarget();
            ex.setPath(new java.util.ArrayList<>());
            ex.startBreaking(scaffold);
            ex.stop = false;
            kaptainwutax.tungsten.util.ScaffoldRegistry.clear();   // now owned by the break queue
            out.put("ok", true); out.put("queued", scaffold.size());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** How many scaffold blocks are currently recorded (not yet cleaned). */
    public int scaffoldCount() {
        return kaptainwutax.tungsten.util.ScaffoldRegistry.size();
    }

    // ── //replace — stateful break-then-place over the selection ──────────────
    private java.util.List<net.minecraft.util.math.BlockPos> _replaceCells = null;
    private String _replaceToName = null;

    private boolean blockNameMatches(net.minecraft.block.BlockState st, String name) {
        if (name == null || name.isEmpty() || name.equals("*") || name.equalsIgnoreCase("any"))
            return !st.isAir();   // "any"/"*" = replace any non-air block
        String want = name.contains(":") ? name : "minecraft:" + name;
        return net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString().equals(want);
    }

    /** //replace: swap every selection cell whose block is `fromName` (or "*"/"any" =
     *  any non-air) for `toName`. TWO phases via the executor: BREAK the matching cells
     *  (in reach; same drift-immune break queue as mineBlocks), then poll replaceStatus()
     *  which PLACES `toName` once the breaks drain. Real survival placement (not a server
     *  fill). Reposition (gotoXYZ) if remaining stalls out of reach. Agent primitive. */
    public Map<String, Object> replaceSelection(String fromName, String toName) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (_selMin == null) { out.put("ok", false); out.put("reason", "no selection — call select() first"); return out; }
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            if (ex == null) { out.put("ok", false); out.put("reason", "no executor"); return out; }
            java.util.List<net.minecraft.util.math.BlockPos> cells = new java.util.ArrayList<>();
            for (int y = _selMin[1]; y <= _selMax[1]; y++)
                for (int x = _selMin[0]; x <= _selMax[0]; x++)
                    for (int z = _selMin[2]; z <= _selMax[2]; z++) {
                        net.minecraft.util.math.BlockPos p = new net.minecraft.util.math.BlockPos(x, y, z);
                        if (blockNameMatches(client.world.getBlockState(p), fromName)) cells.add(p);
                    }
            if (cells.isEmpty()) { out.put("ok", true); out.put("matched", 0); out.put("phase", "done");
                out.put("reason", "no cells match " + fromName); return out; }
            _replaceCells = cells;
            _replaceToName = toName;
            // point mining-resume at the bot so it doesn't wander to a stale goal
            kaptainwutax.tungsten.TungstenMod.TARGET = client.player.getPos();
            kaptainwutax.tungsten.TungstenMod.markGotoTarget();
            ex.setPath(new java.util.ArrayList<>());
            ex.startBreaking(cells);
            out.put("ok", true); out.put("matched", cells.size()); out.put("phase", "breaking");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Poll //replace: phase = breaking (breaks draining; reposition if remaining stalls) ->
     *  placing (fills toName bottom-up, in reach, capped per call) -> done. */
    public Map<String, Object> replaceStatus() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            int breaking = (ex != null && ex.breakQueue != null) ? ex.breakQueue.size() : 0;
            if (breaking > 0) { out.put("ok", true); out.put("phase", "breaking"); out.put("remaining", breaking); return out; }
            if (_replaceCells == null) { out.put("ok", true); out.put("phase", "idle"); return out; }

            // A CELL THAT IS STILL THE OLD BLOCK IS NOT FINISHED WITH — it is waiting to be
            // BROKEN. This loop used to skip anything non-replaceable as "already filled" and
            // then null the whole list, so every cell the break phase had not yet reached was
            // thrown away silently. Measured on the stand: //replace on a 3-cell column reported
            // matched=3, queued=1, placed=1 — one cell converted, two lost, and the caller was
            // told "placing" as though nothing had gone wrong.
            //
            // The break queue going empty does NOT mean every block broke; the executor drops
            // what it cannot reach. So each poll re-derives the state from the WORLD, which is
            // the only honest source, and keeps the list until every cell actually holds the
            // wanted block.
            _replaceCells.sort(java.util.Comparator.comparingInt(net.minecraft.util.math.BlockPos::getY));
            java.util.List<net.minecraft.util.math.BlockPos> toBreak = new java.util.ArrayList<>();
            java.util.List<net.minecraft.util.math.BlockPos> toPlace = new java.util.ArrayList<>();
            for (net.minecraft.util.math.BlockPos p : _replaceCells) {
                net.minecraft.block.BlockState st = client.world.getBlockState(p);
                if (blockNameMatches(st, _replaceToName)) continue;        // done: it is the new block
                if (st.isReplaceable()) toPlace.add(p); else toBreak.add(p);
            }
            if (toBreak.isEmpty() && toPlace.isEmpty()) {
                _replaceCells = null;
                _replaceToName = null;
                out.put("ok", true); out.put("phase", "done");
                return out;
            }
            if (!toBreak.isEmpty()) {
                // OUT OF REACH IS NOT A REASON TO SPIN. The executor abandons a dig the moment the
                // block is further than 4.5 away, and this poll used to just hand the same job
                // back, forever: measured as "Mining aborted: ticks=1 dist=5.12" on repeat, with
                // the bot four and a half blocks too far and nobody walking it in. The build queue
                // learned to walk (C5.10); the break side never did, so it does it here — same
                // question, same helper.
                net.minecraft.util.math.BlockPos first = toBreak.get(0);
                double reach = client.player.getEyePos()
                        .distanceTo(net.minecraft.util.math.Vec3d.ofCenter(first));
                if (reach > 4.0) {
                    net.minecraft.util.math.BlockPos stand =
                            kaptainwutax.tungsten.helpers.BlockPlaceHelper.workStand(client.world, first);
                    if (stand != null && !client.player.getBlockPos().equals(stand)) {
                        kaptainwutax.tungsten.task.FastNavigator.startExact(stand);
                        out.put("ok", true); out.put("phase", "walking");
                        out.put("remaining", toBreak.size());
                        out.put("walkingTo", stand.toShortString());
                        out.put("dist", String.format("%.2f", reach));
                        return out;
                    }
                }
                if (ex != null) {
                    ex.startBreaking(toBreak);
                }
                out.put("ok", true); out.put("phase", "breaking");
                out.put("remaining", toBreak.size());
                out.put("toPlace", toPlace.size());
                return out;
            }
            // Only placing left. Enqueue once — re-issuing every poll would clear the queue and
            // cancel a walk that is already under way.
            if (kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued() == 0) {
                kaptainwutax.tungsten.helpers.BlockPlaceHelper.beginBatch(toPlace, _replaceToName);
            }
            out.put("ok", true); out.put("phase", "placing");
            out.put("queued", toPlace.size());
            out.put("poll", "buildQueue(), then replaceStatus() again to confirm");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** SCHEMATIC placement core: place a batch of TYPED blocks — a list of
     *  [x, y, z, blockName] (absolute world coords) — bottom-up so each cell has support,
     *  in reach, capped per call. The cognitive agent parses a .schem/.litematic/.nbt into
     *  this block list (anchored at a chosen origin) and drives the build: buildBlocks ->
     *  reposition (gotoXYZ) for `remaining` (out of reach / no support yet) -> buildBlocks
     *  again. Real survival placement (placeBlockAtRaw, protection rules apply). Equips each
     *  named block from the hotbar (skips re-equip when the type is unchanged). The
     *  build-order PLANNING (which origin, layering, don't-wall-yourself-in) and material
     *  sourcing stay the agent's job — this is the executor primitive. */
    public Map<String, Object> buildBlocks(Object blocksObj) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            java.util.List<int[]> pos = new java.util.ArrayList<>();
            java.util.List<String> names = new java.util.ArrayList<>();
            if (blocksObj instanceof java.util.List<?> list) for (Object o : list) {
                if (o instanceof java.util.List<?> b && b.size() >= 4) {
                    pos.add(new int[]{((Number) b.get(0)).intValue(), ((Number) b.get(1)).intValue(),
                            ((Number) b.get(2)).intValue()});
                    names.add(String.valueOf(b.get(3)));
                }
            }
            if (pos.isEmpty()) { out.put("ok", false); out.put("reason", "no blocks (expect [[x,y,z,name],...])"); return out; }
            // place bottom-up so a cell's support (floor / already-placed block below) exists
            Integer[] order = new Integer[pos.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> Integer.compare(pos.get(a)[1], pos.get(b)[1]));
            // Hand the batch to the tick-driven build queue, in bottom-up order, grouping runs of
            // the same block type so the queue re-equips only when the type actually changes.
            // (It used to place up to 64 of them inside this one client tick.)
            int queued = 0, already = 0;
            String runName = null;
            boolean first = true;   // the first run REPLACES the previous batch, the rest append
            java.util.List<net.minecraft.util.math.BlockPos> run = new java.util.ArrayList<>();
            for (int oi : order) {
                int[] p = pos.get(oi);
                String name = names.get(oi);
                net.minecraft.util.math.BlockPos bp = new net.minecraft.util.math.BlockPos(p[0], p[1], p[2]);
                if (!client.world.getBlockState(bp).isReplaceable()) { already++; continue; }
                if (runName != null && !runName.equals(name)) {
                    if (first) { kaptainwutax.tungsten.helpers.BlockPlaceHelper.beginBatch(run, runName); first = false; }
                    else kaptainwutax.tungsten.helpers.BlockPlaceHelper.enqueue(run, runName);
                    queued += run.size();
                    run = new java.util.ArrayList<>();
                }
                runName = name;
                run.add(bp);
            }
            if (!run.isEmpty()) {
                if (first) kaptainwutax.tungsten.helpers.BlockPlaceHelper.beginBatch(run, runName);
                else kaptainwutax.tungsten.helpers.BlockPlaceHelper.enqueue(run, runName);
                queued += run.size();
            }
            out.put("ok", true);
            out.put("queued", queued);
            out.put("already", already);         // already occupied (skipped)
            out.put("queueTotal", kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued());
            out.put("poll", "buildQueue()");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Test / agent entry for the `;;` WorldEdit command handler (the in-game chat path
     *  fires the same handler from SendChatEvent). Reads the player + crosshair block on
     *  the client thread, then runs the handler. E.g. we("pos1"), we("set stone"),
     *  we("replace stone cobblestone"), we("cyl glass"). */
    public Map<String, Object> we(String cmd) {
        int[][] pos = onClientThread(() -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            int[] pb = null, cb = null;
            if (mc.player != null) {
                net.minecraft.util.math.BlockPos p = mc.player.getBlockPos();
                pb = new int[]{p.getX(), p.getY(), p.getZ()};
            }
            if (mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bhr
                    && mc.crosshairTarget.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
                net.minecraft.util.math.BlockPos p = bhr.getBlockPos();
                cb = new int[]{p.getX(), p.getY(), p.getZ()};
            }
            return new int[][]{pb, cb};
        }, new int[][]{null, null});
        Map<String, Object> res = adris.altoclef.commands.worldedit.WorldEditCommands.handle(_mod, cmd, pos[0], pos[1]);
        Map<String, Object> out = new HashMap<>(res == null ? Map.of() : res);
        out.put("cmd", cmd);
        out.put("pb", pos[0] == null ? "null" : (pos[0][0] + "," + pos[0][1] + "," + pos[0][2]));
        return out;
    }

    // ── //copy + //paste clipboard ────────────────────────────────────────────
    private java.util.List<Object> _clipboard = null;   // [dx,dy,dz,name] relative to sel min

    /** //copy — snapshot the NON-AIR blocks of the selection into a clipboard, as offsets
     *  from the selection's min corner. Paste re-anchors them at the player. */
    public Map<String, Object> copySelection() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (_selMin == null) { out.put("ok", false); out.put("reason", "no selection"); return out; }
            java.util.List<Object> clip = new java.util.ArrayList<>();
            int ox = _selMin[0], oy = _selMin[1], oz = _selMin[2];
            for (int y = _selMin[1]; y <= _selMax[1]; y++)
                for (int x = _selMin[0]; x <= _selMax[0]; x++)
                    for (int z = _selMin[2]; z <= _selMax[2]; z++) {
                        net.minecraft.block.BlockState st = client.world.getBlockState(new net.minecraft.util.math.BlockPos(x, y, z));
                        if (st.isAir()) continue;
                        clip.add(java.util.List.of(x - ox, y - oy, z - oz,
                                net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString()));
                    }
            _clipboard = clip;
            out.put("ok", true); out.put("copied", clip.size());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** //paste — place the clipboard at the player's block position (min corner anchor).
     *  Reuses buildBlocks (own onClientThread — no nesting since we are off it here). */
    public Map<String, Object> pasteClipboard() {
        if (_clipboard == null || _clipboard.isEmpty()) return Map.of("ok", false, "reason", "clipboard empty (//copy first)");
        int[] anchor = onClientThread(() -> {
            var p = MinecraftClient.getInstance().player;
            if (p == null) return null;
            net.minecraft.util.math.BlockPos b = p.getBlockPos();
            return new int[]{b.getX(), b.getY(), b.getZ()};
        }, null);
        if (anchor == null) return Map.of("ok", false, "reason", "not in game");
        java.util.List<Object> abs = new java.util.ArrayList<>();
        for (Object o : _clipboard) {
            java.util.List<?> c = (java.util.List<?>) o;
            abs.add(java.util.List.of(anchor[0] + ((Number) c.get(0)).intValue(),
                    anchor[1] + ((Number) c.get(1)).intValue(),
                    anchor[2] + ((Number) c.get(2)).intValue(), c.get(3)));
        }
        return buildBlocks(abs);
    }

    // ── //undo — snapshot the selection before a modifying op, restore on undo ──
    private final java.util.Deque<java.util.List<Object>> _undoStack = new java.util.ArrayDeque<>();
    private java.util.List<Object> _undoBuildPending = null;   // non-air blocks to rebuild after break
    private static final int UNDO_MAX_CELLS = 4096;
    private static final int UNDO_MAX_STACK = 10;

    /** Snapshot the selection's blocks (all cells, incl. air) so //undo can restore them.
     *  Auto-called before a modifying WE op. Skips huge selections (cap). */
    public Map<String, Object> undoSnapshot() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || _selMin == null) { out.put("ok", false); out.put("reason", "no selection"); return out; }
            long vol = (long) (_selMax[0] - _selMin[0] + 1) * (_selMax[1] - _selMin[1] + 1) * (_selMax[2] - _selMin[2] + 1);
            if (vol > UNDO_MAX_CELLS) { out.put("ok", false); out.put("reason", "selection too big for undo (" + vol + ")"); return out; }
            java.util.List<Object> snap = new java.util.ArrayList<>();
            for (int y = _selMin[1]; y <= _selMax[1]; y++)
                for (int x = _selMin[0]; x <= _selMax[0]; x++)
                    for (int z = _selMin[2]; z <= _selMax[2]; z++) {
                        net.minecraft.block.BlockState st = client.world.getBlockState(new net.minecraft.util.math.BlockPos(x, y, z));
                        snap.add(java.util.List.of(x, y, z,
                                st.isAir() ? "air" : net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString()));
                    }
            _undoStack.push(snap);
            while (_undoStack.size() > UNDO_MAX_STACK) _undoStack.removeLast();
            out.put("ok", true); out.put("snapshot", snap.size()); out.put("depth", _undoStack.size());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** //undo — restore the last snapshot: break the whole region, then poll undoStatus which
     *  rebuilds the snapshot's non-air blocks. Reuses the break queue + buildBlocks. */
    public Map<String, Object> undoLast() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (_undoStack.isEmpty()) { out.put("ok", false); out.put("reason", "nothing to undo"); return out; }
            var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
            if (ex == null) { out.put("ok", false); out.put("reason", "no executor"); return out; }
            java.util.List<Object> snap = _undoStack.pop();
            java.util.List<net.minecraft.util.math.BlockPos> breakAll = new java.util.ArrayList<>();
            java.util.List<Object> rebuild = new java.util.ArrayList<>();
            for (Object o : snap) {
                java.util.List<?> c = (java.util.List<?>) o;
                int x = ((Number) c.get(0)).intValue(), y = ((Number) c.get(1)).intValue(), z = ((Number) c.get(2)).intValue();
                breakAll.add(new net.minecraft.util.math.BlockPos(x, y, z));
                if (!"air".equals(c.get(3))) rebuild.add(o);
            }
            kaptainwutax.tungsten.TungstenMod.TARGET = client.player.getPos();
            kaptainwutax.tungsten.TungstenMod.markGotoTarget();
            ex.setPath(new java.util.ArrayList<>());
            ex.startBreaking(breakAll);
            ex.stop = false;
            _undoBuildPending = rebuild;
            out.put("ok", true); out.put("phase", "breaking"); out.put("rebuild", rebuild.size());
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Poll //undo: breaking (region clearing) -> placing (rebuild snapshot) -> done. */
    public Map<String, Object> undoStatus() {
        var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
        int breaking = (ex != null && ex.breakQueue != null) ? ex.breakQueue.size() : 0;
        if (breaking > 0) return Map.of("ok", true, "phase", "breaking", "remaining", breaking);
        if (_undoBuildPending == null) return Map.of("ok", true, "phase", "idle");
        java.util.List<Object> b = _undoBuildPending;
        _undoBuildPending = null;
        Map<String, Object> r = buildBlocks(b);   // rebuild the snapshot's non-air blocks
        Map<String, Object> out = new HashMap<>(r);
        out.put("phase", Boolean.TRUE.equals(r.get("complete")) ? "done" : "placing");
        if (!Boolean.TRUE.equals(r.get("complete"))) _undoBuildPending = b;   // reposition + poll again
        return out;
    }

    /** @@schem load — read a .schem / .schematic / .litematic from the game dir's `schematics`
     *  folder (via baritone's parsers), convert to blocks anchored at the player, and BUILD via
     *  buildBlocks. Download real ones from minecraft-schematics.com into <gamedir>/schematics/.
     *  Parse+convert on the client thread (registry-safe); build off it (no onClientThread nest). */
    public Map<String, Object> loadSchem(String name) {
        Map<String, Object> parsed = onClientThread(() -> {
            Map<String, Object> o = new HashMap<>();
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) { o.put("ok", false); o.put("reason", "not in game"); return o; }
            java.io.File dir = new java.io.File(mc.runDirectory, "schematics");
            java.io.File f = new java.io.File(dir, name);
            if (!f.exists()) {
                for (String ext : new String[]{".schem", ".schematic", ".litematic"}) {
                    java.io.File cand = new java.io.File(dir, name + ext);
                    if (cand.exists()) { f = cand; break; }
                }
            }
            if (!f.exists()) { o.put("ok", false); o.put("reason", "not found in " + dir.getAbsolutePath()); return o; }
            // ⛔ SCHEMATIC PARSING IS OUT WITH THE LEGACY MODULE (G-0, 2026-08-24).
            //
            // The .litematic / .schematic / .schem readers lived in baritone.utils.schematic,
            // and this endpoint used them to hand an agent a block list. Porting three NBT
            // formats is its own job, so the endpoint says so rather than pretending: no
            // fallback, no silent empty list, and the loss is written down in TODOS.
            o.put("ok", false);
            o.put("reason", "schematic parsing removed with the legacy module (G-0); "
                    + "needs a native .litematic/.schematic/.schem reader");
            return o;
            // (the legacy parser call that stood here is deleted, not commented out)

            // (the block-walk over the parsed schematic went with the parser)
        }, Map.of("ok", false, "reason", "client thread timeout"));
        if (!Boolean.TRUE.equals(parsed.get("ok"))) return parsed;
        @SuppressWarnings("unchecked")
        java.util.List<Object> blocks = (java.util.List<Object>) parsed.get("blocks");
        if (blocks.isEmpty()) return Map.of("ok", false, "reason", "no non-air blocks in schematic");
        Map<String, Object> r = buildBlocks(blocks);   // build off the client thread
        Map<String, Object> out = new HashMap<>(parsed);
        out.remove("blocks");
        out.put("blockCount", blocks.size());
        out.put("build", r);
        return out;
    }

    /** //size — the selection's dimensions + volume (or a no-selection note). */
    public Map<String, Object> selectionSize() {
        Map<String, Object> out = new HashMap<>();
        if (_selMin == null) { out.put("ok", false); out.put("reason", "no selection"); return out; }
        out.put("ok", true);
        out.put("min", _selMin[0] + "," + _selMin[1] + "," + _selMin[2]);
        out.put("max", _selMax[0] + "," + _selMax[1] + "," + _selMax[2]);
        int dx = _selMax[0] - _selMin[0] + 1, dy = _selMax[1] - _selMin[1] + 1, dz = _selMax[2] - _selMin[2] + 1;
        out.put("size", dx + "x" + dy + "x" + dz);
        out.put("volume", dx * dy * dz);
        out.put("clipboard", _clipboard == null ? 0 : _clipboard.size());
        return out;
    }

    /** Shared fill core for //set, //walls, //hollow, //cyl and //sphere. HANDS the matching
     *  selection cells to the tick-driven build queue, bottom-up so each cell has support (the
     *  floor, or a block this same queue placed below it) by the time it is reached.
     *
     *  <p>This used to place them itself, in a loop, inside one client tick — up to 96 blocks
     *  between two frames, which is the clip where six panes of glass appeared at once. A block
     *  costs four ticks to place (helpers/BlockPlaceHelper, ported from baritone), so "fill this
     *  region" is not a question anyone can answer inside a single call. It is work handed over:
     *  the queue aims and places one cell at a time, and the agent polls buildQueue().
     *
     *  Returns queued (cells accepted) / already (non-replaceable, nothing owed) / queueTotal. */
    private Map<String, Object> fillCells(String blockName, String op, java.util.function.Predicate<int[]> include) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            out.put("op", op);
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (_selMin == null) { out.put("ok", false); out.put("reason", "no selection — call select() first"); return out; }
            java.util.List<net.minecraft.util.math.BlockPos> cells = new java.util.ArrayList<>();
            int already = 0;
            for (int y = _selMin[1]; y <= _selMax[1]; y++) {   // bottom-up
                for (int x = _selMin[0]; x <= _selMax[0]; x++) {
                    for (int z = _selMin[2]; z <= _selMax[2]; z++) {
                        if (!include.test(new int[]{x, y, z})) continue;
                        net.minecraft.util.math.BlockPos p = new net.minecraft.util.math.BlockPos(x, y, z);
                        if (!client.world.getBlockState(p).isReplaceable()) { already++; continue; }
                        cells.add(p);
                    }
                }
            }
            kaptainwutax.tungsten.helpers.BlockPlaceHelper.beginBatch(cells, blockName);
            out.put("ok", true);
            out.put("queued", cells.size());
            out.put("already", already);
            out.put("queueTotal", kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued());
            out.put("poll", "buildQueue()");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Poll the tick-driven build queue (//set, //walls, //hollow, //cyl, //sphere, buildBlocks,
     *  //replace). Placement runs at the human rate — one block per 4 ticks, baritone's
     *  rightClickSpeed — so a big region takes as long as it takes; this is how the agent watches
     *  it. `deferred` are cells the queue could not reach or had nothing to place against: walk
     *  closer (gotoXYZ) and re-issue for those. `done` = nothing left queued. */
    public Map<String, Object> buildQueue() {
        Map<String, Object> out = new HashMap<>();
        var deferred = kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferred();
        out.put("ok", true);
        out.put("queued", kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued());
        out.put("placed", kaptainwutax.tungsten.helpers.BlockPlaceHelper.placedFromQueue());
        out.put("already", kaptainwutax.tungsten.helpers.BlockPlaceHelper.alreadyFilled());
        out.put("deferredCount", deferred.size());
        // WHY they were deferred: noFace = nothing placeable was visible from where the bot
        // stood (walk closer), timeout = a face existed but the aim never got there (an aim bug).
        out.put("deferNoFace", kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferNoFace);
        out.put("deferTimeout", kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferTimeout);
        out.put("deferProtected", kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferProtected);
        out.put("walkStarted", kaptainwutax.tungsten.helpers.BlockPlaceHelper.walkStarted);
        out.put("walkWalkerAtStop", kaptainwutax.tungsten.helpers.BlockPlaceHelper.buildWalkWalkerAtStop);
        out.put("walkWalkerStopped", kaptainwutax.tungsten.helpers.BlockPlaceHelper.buildWalkWalkerStopped);
        out.put("walkDebug", kaptainwutax.tungsten.helpers.BlockPlaceHelper.walkDebug);
        // The two reasons that are NOT "stand somewhere else": the block cannot survive in that
        // cell, and the named block is not in the hotbar at all.
        out.put("deferNoSupport", kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferNoSupport);
        out.put("deferNoMaterial", kaptainwutax.tungsten.helpers.BlockPlaceHelper.deferNoMaterial);
        out.put("blockedByOwnBody", kaptainwutax.tungsten.helpers.BlockPlaceHelper.blockedByOwnBody);
        out.put("walkToBuild", kaptainwutax.tungsten.helpers.BlockPlaceHelper.walkToBuild());
        java.util.List<String> d = new java.util.ArrayList<>();
        for (var p : deferred) d.add(p.getX() + "," + p.getY() + "," + p.getZ());
        out.put("deferred", d);
        out.put("done", kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued() == 0);
        return out;
    }

    /** Who moves the bot while it builds. ON (default): the queue walks itself to a position
     *  each cell is placeable from — the port of baritone's BuilderProcess placement goal, which
     *  is what lets it reach the top of a column or the far side of a wall. OFF: the queue places
     *  only what is visible from where it stands and hands the rest back through
     *  buildQueue().deferred, for an agent that wants to own movement itself. */
    public Map<String, Object> setBuilderWalks(boolean on) {
        kaptainwutax.tungsten.helpers.BlockPlaceHelper.setWalkToBuild(on);
        return Map.of("ok", true, "walkToBuild", on);
    }

    /** Executor + task state in one string — for telling "this run is broken" apart from
     *  "the previous run left something behind". */
    public String execState() {
        var ex = kaptainwutax.tungsten.TungstenModDataContainer.EXECUTOR;
        var pf = kaptainwutax.tungsten.TungstenModDataContainer.PATHFINDER;
        return (ex == null ? "no-exec" : ex.debugState())
                + " pfStop=" + (pf == null ? "?" : pf.stop.get())
                + " pfActive=" + (pf == null ? "?" : pf.active.get())
                + " pillar=" + kaptainwutax.tungsten.task.PillarTask.isActive()
                + " nav=" + kaptainwutax.tungsten.task.FastNavigator.isActive()
                + " buildQ=" + kaptainwutax.tungsten.helpers.BlockPlaceHelper.queued()
                + " | planCalls=" + kaptainwutax.tungsten.task.FollowEntityTask.planCalls
                + " usable=" + kaptainwutax.tungsten.task.FollowEntityTask.planUsable
                + " tooShort=" + kaptainwutax.tungsten.task.FollowEntityTask.planTooShort
                + " physFallback=" + kaptainwutax.tungsten.task.FollowEntityTask.physicsFallbacks
                // Does the follow task RUN at all? tick() returns immediately when inactive, so a
                // climbing tickInactive means the chase is switched off, not stuck.
                + " | followCalled=" + kaptainwutax.tungsten.task.FollowEntityTask.tickCalled
                + " active=" + kaptainwutax.tungsten.task.FollowEntityTask.tickActive
                + " inactive=" + kaptainwutax.tungsten.task.FollowEntityTask.tickInactive
                // The live-steer branch suppresses BOTH planners, resets the replan clock and
                // returns — so if steerTicks is what climbs during a stall, the chase is not
                // stuck for want of a plan, it is steering into something.
                + " steer=" + kaptainwutax.tungsten.task.FollowEntityTask.steerTicks
                + " los0=" + kaptainwutax.tungsten.task.FollowEntityTask.losBlocked
                + " cooldown=" + kaptainwutax.tungsten.task.FollowEntityTask.cooldownTicks
                + " | routeCells=" + kaptainwutax.tungsten.task.FollowEntityTask.routeCells
                + " traversable=" + kaptainwutax.tungsten.task.FollowEntityTask.traversableCells
                + " routes=" + kaptainwutax.tungsten.task.FollowEntityTask.routeSamples
                + " | edges trav=" + kaptainwutax.tungsten.path.movements.MovementQueue.edgeTraverse
                + " asc=" + kaptainwutax.tungsten.path.movements.MovementQueue.edgeAscend
                + " desc=" + kaptainwutax.tungsten.path.movements.MovementQueue.edgeDescend
                + " diag=" + kaptainwutax.tungsten.path.movements.MovementQueue.edgeDiagonal
                + " other=" + kaptainwutax.tungsten.path.movements.MovementQueue.edgeOther;
    }

    /**
     * Where block breaks with real progress were thrown away, and how often: "resets=N site=count ...".
     * A site is the first frame of mod code on the stack ("cancel@" = cancelBlockBreaking, "retarget@"
     * = the break switched blocks). Call after a dig that never finishes; pass clear=true to reset.
     */
    /** The last 80 raw block-break events (update/ATTACK/BREAK/CANCEL with vanilla's break state). */
    public String breakEvents() {
        // Keep the transitions (ATTACK/BREAK/CANCEL) and the update right before each one.
        String[] ev = adris.altoclef.control.BreakResetTrace.events().split(java.util.regex.Pattern.quote(" | "));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ev.length; i++) {
            boolean key = !ev[i].contains(" update ");
            boolean beforeKey = i + 1 < ev.length && !ev[i + 1].contains(" update ");
            if (key || beforeKey) sb.append(ev[i]).append(" | ");
        }
        return sb.toString();
    }

    public String breakResetStats(boolean clear) {
        String s = adris.altoclef.control.BreakResetTrace.summary();
        if (clear) adris.altoclef.control.BreakResetTrace.clear();
        return s;
    }

    /** Abandon whatever the build queue still owes (//set gone wrong, wrong selection). */
    public Map<String, Object> buildQueueClear() {
        // Clearing now also releases the batch's movement keys and navigator state.
        return onClientThread(() -> {
            kaptainwutax.tungsten.helpers.BlockPlaceHelper.clearQueue();
            return Map.<String, Object>of("ok", true, "queued", 0);
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Compact battle game-state for a cognitive agent (TODO 6.1) — one call
     *  that lets the agent "see" the fight without pixel screenshots: self
     *  (hp/pos/held/onGround/blocks), and nearby players (name/pos/distance/
     *  health-visible/hostile-facing). The agent uses this to pick tactics
     *  (attack/retreat/bridge/buy) and drives the mod primitives. Read-only. */
    /** Fly to (x,y,z) on an elytra: equips it, takes off, climbs on fireworks above the terrain,
     *  glides down near the target. Fire-and-poll with flyStatus. Needs an elytra and
     *  fireworks in the inventory (creativeGive them in creative). */
    public Map<String, Object> flyTo(int x, int y, int z) {
        return flyTo(x, y, z, false);
    }

    /** Elytra flight; low = low-level (бреющий), a few blocks over the ground all the way. */
    public Map<String, Object> flyTo(int x, int y, int z, boolean low) {
        return flyTo(x, y, z, low, 0);
    }

    /** Elytra flight with figures on the way (tricks: how many, 0..8): rolls, candles, spirals,
     *  figure eights, flown only high over everything and clear ahead. */
    public Map<String, Object> flyTo(int x, int y, int z, boolean low, int tricks) {
        return onClientThread(() -> adris.altoclef.util.agent.ElytraFlight.start(x + 0.5, y, z + 0.5, low, tricks),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** Elytra route: "x,z;x,z;..." flown through without landing, landing at the last point. */
    public Map<String, Object> flyRoute(String points, boolean low, int tricks) {
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        for (String part : points.split(";")) {
            String[] xz = part.trim().split(",");
            if (xz.length < 2) continue;
            try {
                pts.add(new double[] {Integer.parseInt(xz[0].trim()) + 0.5, 70, Integer.parseInt(xz[1].trim()) + 0.5});
            } catch (NumberFormatException ignored) {
            }
        }
        double[][] arr = pts.toArray(new double[0][]);
        return onClientThread(() -> adris.altoclef.util.agent.ElytraFlight.startRoute(arr, low, tricks),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** Camera for recordings: perspective 0 first person, 1 behind, 2 in front; hud false hides the
     *  HUD (F1). */
    public Map<String, Object> camera(int perspective, boolean hud) {
        return onClientThread(() -> {
            setPerspective(perspective);
            MinecraftClient.getInstance().options.hudHidden = !hud;
            return Map.<String, Object>of("ok", true, "perspective", perspective, "hud", hud);
        }, Map.<String, Object>of("ok", false));
    }

    /** Elytra steering for this client only, not saved (ElytraFlight.flySettings). */
    public Map<String, Object> flySettings(Boolean solver, Boolean routeSearch, Boolean routePlan, Double rocketCost) {
        return adris.altoclef.util.agent.ElytraFlight.flySettings(solver, routeSearch, routePlan, rocketCost);
    }

    /** Fly through rings: centres "x,y,z;x,y,z;..." in order (ElytraFlight.startRings). */
    public Map<String, Object> flyRings(String points) {
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        for (String part : points.split(";")) {
            String[] v = part.trim().split(",");
            if (v.length < 3) continue;
            try {
                pts.add(new double[] {Double.parseDouble(v[0].trim()), Double.parseDouble(v[1].trim()),
                        Double.parseDouble(v[2].trim())});
            } catch (NumberFormatException ignored) {
            }
        }
        double[][] arr = pts.toArray(new double[0][]);
        return onClientThread(() -> adris.altoclef.util.agent.ElytraFlight.startRings(arr),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    public Map<String, Object> flyStatus() {
        return adris.altoclef.util.agent.ElytraFlight.status();
    }

    /** Fly as a wingman beside a player who is flying an elytra; lands next to them. */
    public Map<String, Object> flyFollow(String nick) {
        return onClientThread(() -> adris.altoclef.util.agent.ElytraFlight.startFollow(nick),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** Swim to the nearest dry shore within radius (the pathfinder is poor in water). */
    public Map<String, Object> swimToShore(int radius) {
        return onClientThread(() -> adris.altoclef.util.agent.SwimToShore.start(radius),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** A fireworks show from the ground: count colored rockets in a fan ahead (creative). */
    public Map<String, Object> salute(int count) {
        return onClientThread(() -> adris.altoclef.util.agent.Salute.start(count),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    public Map<String, Object> saluteStatus() {
        return adris.altoclef.util.agent.Salute.status();
    }

    public Map<String, Object> swimStatus() {
        return adris.altoclef.util.agent.SwimToShore.status();
    }

    /** Game-only video to <game dir>/recordings/<name>.mp4 (FrameRecorder); fps up to 20. */
    public Map<String, Object> recordStart(String name, int fps) {
        return onClientThread(() -> adris.altoclef.util.agent.FrameRecorder.start(name, fps),
                Map.<String, Object>of("ok", false, "reason", "no client thread"));
    }

    /** The last n ticks of gliding (FlightLog): to check the elytra physics model against the game. */
    public Map<String, Object> flightLog(int n) {
        return adris.altoclef.util.agent.FlightLog.last(n);
    }

    public Map<String, Object> recordStop() {
        return adris.altoclef.util.agent.FrameRecorder.stop();
    }

    public Map<String, Object> flyStop() {
        adris.altoclef.util.agent.ElytraFlight.stop();
        adris.altoclef.util.agent.CreativeWingman.stop("stopped");
        return adris.altoclef.util.agent.ElytraFlight.status();
    }

    /** Creative only: fly beside a player who creative-flies (hovers), land when they stand. */
    public Map<String, Object> hoverFollow(String nick) {
        adris.altoclef.util.agent.ElytraFlight.register();
        return onClientThread(() -> adris.altoclef.util.agent.CreativeWingman.start(nick),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** Creative only: fly to block x, z with no elytra and land on the top surface there. */
    public Map<String, Object> hoverTo(int x, int z) {
        adris.altoclef.util.agent.ElytraFlight.register();
        return onClientThread(() -> adris.altoclef.util.agent.CreativeWingman.startTo(x, z),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    /** Creative only: fly to block x, z and stop with the feet at y, staying up in the air. */
    public Map<String, Object> hoverAt(int x, int y, int z) {
        adris.altoclef.util.agent.ElytraFlight.register();
        return onClientThread(() -> adris.altoclef.util.agent.CreativeWingman.startTo(x, z, y),
                Map.of("phase", "failed", "reason", "client thread timeout"));
    }

    public Map<String, Object> hoverStatus() {
        return adris.altoclef.util.agent.CreativeWingman.status();
    }

    /** Creative mode only: take an item from the creative inventory into a free slot, the same
     *  packet the creative screen sends. No /give and no operator rights needed. Survival gets
     *  ok=false with a reason; there the agent mines and crafts instead. */
    public Map<String, Object> creativeGive(String itemId, int count) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.interactionManager == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (!me.getAbilities().creativeMode) { out.put("ok", false); out.put("reason", "not creative"); return out; }
            net.minecraft.item.Item item = itemById(itemId);
            if (item == null) { out.put("ok", false); out.put("reason", "unknown item " + itemId); return out; }
            int left = Math.max(1, Math.min(count, 64 * 9));
            var inv = me.getInventory();
            // Already carried (or worn): nothing more. Every take-off asked for 64 rockets and
            // filled a new slot each time until the whole inventory was rockets.
            int had = me.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST).isOf(item) ? 1 : 0;
            for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(item)) had += inv.getStack(i).getCount();
            if (had >= Math.min(left, item.getMaxCount())) {
                out.put("ok", true); out.put("given", 0); out.put("had", had);
                return out;
            }
            int given = creativeFill(client, me, item, left);
            out.put("ok", given > 0);
            out.put("given", given);
            if (given == 0) out.put("reason", "inventory full");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Creative only: the item in the HOTBAR, where the build queue takes blocks from. Already
     *  there: nothing. A free hotbar slot takes it; with the hotbar full, the last slot's stack
     *  moves to a free inventory slot first (nothing is thrown or overwritten). */
    public Map<String, Object> creativeGiveHotbar(String itemId, int count) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.interactionManager == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (!me.getAbilities().creativeMode) { out.put("ok", false); out.put("reason", "not creative"); return out; }
            net.minecraft.item.Item item = itemById(itemId);
            if (item == null) { out.put("ok", false); out.put("reason", "unknown item " + itemId); return out; }
            var inv = me.getInventory();
            int slot = -1;
            for (int i = 0; i < 9 && slot < 0; i++) if (inv.getStack(i).isOf(item)) slot = i;
            for (int i = 0; i < 9 && slot < 0; i++) if (inv.getStack(i).isEmpty()) slot = i;
            // A slot this call filled before (the last colour of a build) is taken again: moving
            // each colour out in turn filled the inventory in one ring course (07.11).
            for (int i = 0; i < 9 && slot < 0; i++) {
                if (HOTBAR_GIVEN.contains(inv.getStack(i).getItem())) slot = i;
            }
            if (slot < 0) {
                int free = -1;
                for (int i = 9; i < 36 && free < 0; i++) if (inv.getStack(i).isEmpty()) free = i;
                if (free < 0) { out.put("ok", false); out.put("reason", "inventory full"); return out; }
                slot = 8;
                net.minecraft.item.ItemStack moved = inv.getStack(slot).copy();
                inv.setStack(free, moved.copy());
                client.interactionManager.clickCreativeStack(moved, free);
                out.put("moved", net.minecraft.registry.Registries.ITEM.getId(moved.getItem()) + " to slot " + free);
            }
            net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(item,
                    Math.max(1, Math.min(count, item.getMaxCount())));
            inv.setStack(slot, stack.copy());
            client.interactionManager.clickCreativeStack(stack, 36 + slot);
            HOTBAR_GIVEN.add(item);
            out.put("ok", true);
            out.put("hotbar", slot);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Items creativeGiveHotbar put in the hotbar: their slots are the ones it may fill again. */
    private static final java.util.Set<net.minecraft.item.Item> HOTBAR_GIVEN =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Creative only: take every stack of an item out of the inventory, as dragging it back into
     *  the creative tab does (what a build took from the tab and no longer needs). */
    public Map<String, Object> creativeClear(String itemId) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.interactionManager == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            if (!me.getAbilities().creativeMode) { out.put("ok", false); out.put("reason", "not creative"); return out; }
            net.minecraft.item.Item item = itemById(itemId);
            if (item == null) { out.put("ok", false); out.put("reason", "unknown item " + itemId); return out; }
            var inv = me.getInventory();
            int cleared = 0;
            for (int i = 0; i < 36; i++) {
                if (!inv.getStack(i).isOf(item)) continue;
                cleared += inv.getStack(i).getCount();
                inv.setStack(i, net.minecraft.item.ItemStack.EMPTY);
                client.interactionManager.clickCreativeStack(net.minecraft.item.ItemStack.EMPTY, i < 9 ? 36 + i : i);
            }
            HOTBAR_GIVEN.remove(item);
            out.put("ok", true);
            out.put("cleared", cleared);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** A favourite thing the bot keeps in hand on the ground (Пыхтун: a piece of obsidian from
     *  home). After a landing it takes the place of the rockets, an empty hand takes it between
     *  tasks, and tidyInventory never throws it. A blank item clears it. hold: take it in hand
     *  now -- not in flight, in a salute or a fight. Survival needs it carried; creative can
     *  creativeGive it first. Returns ok, item, carried (count in the inventory), held, and the
     *  reason when hold was asked and it is not in hand. */
    public Map<String, Object> setFavoriteItem(String itemId, boolean hold) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            if (itemId == null || itemId.isBlank()) {
                adris.altoclef.util.agent.ElytraFlight.setFavorite(null);
                out.put("ok", true); out.put("item", ""); out.put("carried", 0); out.put("held", false);
                return out;
            }
            net.minecraft.item.Item item = itemById(itemId);
            if (item == null) { out.put("ok", false); out.put("reason", "unknown item " + itemId); return out; }
            adris.altoclef.util.agent.ElytraFlight.setFavorite(item);
            out.put("ok", true);
            out.put("item", net.minecraft.registry.Registries.ITEM.getId(item).toString());
            var me = MinecraftClient.getInstance().player;
            int carried = 0;
            if (me != null) {
                var inv = me.getInventory();
                for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(item)) carried += inv.getStack(i).getCount();
            }
            out.put("carried", carried);
            String why = hold ? adris.altoclef.util.agent.ElytraFlight.holdFavorite() : null;
            out.put("held", me != null && me.getMainHandStack().isOf(item));
            if (why != null) out.put("reason", why);
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    private static boolean isFavorite(net.minecraft.item.ItemStack st) {
        net.minecraft.item.Item fav = adris.altoclef.util.agent.ElytraFlight.favorite();
        return fav != null && st.isOf(fav);
    }

    /** "cake" or "minecraft:cake" to the item, null when there is no such item. */
    private static net.minecraft.item.Item itemById(String itemId) {
        if (itemId == null || itemId.isBlank()) return null;
        String s = itemId.strip().toLowerCase(java.util.Locale.ROOT);
        net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse(
                s.contains(":") ? s : "minecraft:" + s);
        // getOrEmpty: Registries.get(Identifier) changed shape in 1.21.2 and the preprocessor
        // maps it onto getEntry, which returns a reference, not the item.
        net.minecraft.item.Item item = id == null ? null
                : net.minecraft.registry.Registries.ITEM.getOrEmpty(id).orElse(null);
        return item == net.minecraft.item.Items.AIR ? null : item;
    }

    /** Creative, client thread: put up to count of item into empty main-inventory slots with
     *  the creative tab packet. Returns how many were given (0 when the inventory is full). */
    private static int creativeFill(MinecraftClient client, net.minecraft.client.network.ClientPlayerEntity me,
                                    net.minecraft.item.Item item, int count) {
        var inv = me.getInventory();
        int left = count, given = 0;
        for (int i = 0; i < 36 && left > 0; i++) {
            if (!inv.getStack(i).isEmpty()) continue;
            int n = Math.min(left, item.getMaxCount());
            net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(item, n);
            inv.setStack(i, stack.copy());
            // Player screen handler: hotbar 0..8 is slot 36..44, main 9..35 keeps its index.
            client.interactionManager.clickCreativeStack(stack, i < 9 ? 36 + i : i);
            left -= n;
            given += n;
        }
        return given;
    }

    /** Leave a treasure: drop up to count of an item on the ground at the bot's feet, as a real
     *  item entity a player can pick up. The throw is the inventory screen's Q over a slot
     *  (THROW click on the player screen handler), which the server takes in survival and in
     *  creative alike, so the stack really leaves the bot. Creative first tops the inventory up
     *  from the creative tab when it carries fewer than count. */
    public Map<String, Object> dropItem(String itemId, int count) {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.interactionManager == null || client.getNetworkHandler() == null) {
                out.put("ok", false); out.put("reason", "not in game"); return out;
            }
            net.minecraft.item.Item item = itemById(itemId);
            if (item == null) { out.put("ok", false); out.put("reason", "unknown item " + itemId); return out; }
            String name = net.minecraft.registry.Registries.ITEM.getId(item).toString();
            out.put("item", name);
            int want = Math.max(1, Math.min(count, 64 * 9));
            boolean creative = me.getAbilities().creativeMode;
            var inv = me.getInventory();
            int had = 0;
            for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(item)) had += inv.getStack(i).getCount();
            int given = 0;
            if (had < want && creative) given = creativeFill(client, me, item, want - had);
            // An open container has its own handler and sync id; the server ignores a click on
            // the player handler then. Closing it puts the player handler back.
            if (me.currentScreenHandler != me.playerScreenHandler) me.closeHandledScreen();
            // A throw flies along the look and the server knows the look only from move packets:
            // look down and say so now, so the stack lands at the feet, not a few blocks ahead.
            float pitch = me.getPitch();
            me.setPitch(90f);
            //#if MC >= 12102
            //$$ client.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(
            //$$         me.getYaw(), 90f, me.isOnGround(), me.horizontalCollision));
            //#else
            client.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(
                    me.getYaw(), 90f, me.isOnGround()));
            //#endif
            int dropped = 0;
            // Main inventory first, the hotbar last: the stack in hand is what the bot is using.
            for (int k = 0; k < 36 && dropped < want; k++) {
                int i = k < 27 ? k + 9 : k - 27;
                net.minecraft.item.ItemStack st = inv.getStack(i);
                if (!st.isOf(item)) continue;
                int slot = i < 9 ? 36 + i : i;
                int n = st.getCount();
                if (n <= want - dropped) {
                    // Button 1: the whole stack as one entity, like Ctrl+Q.
                    client.interactionManager.clickSlot(me.playerScreenHandler.syncId, slot, 1,
                            net.minecraft.screen.slot.SlotActionType.THROW, me);
                    dropped += n;
                } else {
                    // Button 0 throws one at a time; they merge into one entity on the ground.
                    for (; dropped < want; dropped++) {
                        client.interactionManager.clickSlot(me.playerScreenHandler.syncId, slot, 0,
                                net.minecraft.screen.slot.SlotActionType.THROW, me);
                    }
                }
            }
            // Then the old look back, or it walks off staring at its boots.
            me.setPitch(pitch);
            //#if MC >= 12102
            //$$ client.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(
            //$$         me.getYaw(), pitch, me.isOnGround(), me.horizontalCollision));
            //#else
            client.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(
                    me.getYaw(), pitch, me.isOnGround()));
            //#endif
            out.put("ok", dropped > 0);
            out.put("dropped", dropped);
            if (creative) out.put("given", given);
            out.put("pos", me.getBlockX() + "," + me.getBlockY() + "," + me.getBlockZ());
            if (dropped == 0) out.put("reason", creative ? "inventory full" : "no " + name + " in inventory");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Items an agent keeps whatever the mode: the flight kit and what rockets are made of. */
    private static final java.util.Set<String> TIDY_KEEP = java.util.Set.of(
            "elytra", "firework_rocket", "paper", "gunpowder", "sugar_cane", "netherite_sword");
    /** Creative: how many stacks of each kit item are worth keeping; more are spare copies. */
    private static final Map<String, Integer> TIDY_KEEP_STACKS = Map.of(
            "elytra", 1, "firework_rocket", 2, "paper", 1, "gunpowder", 1, "sugar_cane", 1, "netherite_sword", 1);
    /** Survival junk the pathfinder digs up; safe to throw away. */
    private static final java.util.Set<String> TIDY_JUNK = java.util.Set.of(
            "dirt", "coarse_dirt", "rooted_dirt", "cobblestone", "cobbled_deepslate", "gravel", "sand",
            "red_sand", "netherrack", "andesite", "diorite", "granite", "tuff", "calcite", "dripstone_block",
            "rotten_flesh", "wheat_seeds", "flint", "stick", "dead_bush", "short_grass", "tall_grass");

    /** Keep at least keepFree empty slots in the main inventory. A full inventory breaks
     *  creativeGive and, worse, the mod cannot move fireworks out of the hand before a right
     *  click, so the bot fires them off on the spot. Creative: empty non-kit slots (the items
     *  are free from the tab anyway). Survival: throw only obvious junk, never tools or loot. */
    public Map<String, Object> tidyInventory(int keepFree) {
        int want = Math.max(0, Math.min(keepFree, 27));
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.interactionManager == null) { out.put("ok", false); out.put("reason", "not in game"); return out; }
            boolean creative = me.getAbilities().creativeMode;
            var inv = me.getInventory();
            int free = 0;
            for (int i = 0; i < 36; i++) if (inv.getStack(i).isEmpty()) free++;
            int freed = 0;
            // In creative, kit stacks beyond these are spare copies the creative tab gave out:
            // they go first. Counted hotbar first, so the stacks at hand are the ones kept.
            java.util.Set<Integer> spare = new java.util.HashSet<>();
            if (creative) {
                Map<String, Integer> seen = new HashMap<>();
                for (int k = 0; k < 36; k++) {
                    int i = k; // hotbar 0..8 first, then main 9..35
                    net.minecraft.item.ItemStack st = inv.getStack(i);
                    if (st.isEmpty()) continue;
                    String id = net.minecraft.registry.Registries.ITEM.getId(st.getItem()).getPath();
                    Integer cap = TIDY_KEEP_STACKS.get(id);
                    if (cap == null && isFavorite(st)) cap = 1; // one lucky stone is plenty
                    if (cap == null) continue;
                    int n = seen.merge(id, 1, Integer::sum);
                    if (n > cap) spare.add(i);
                }
            }
            for (int i : spare) {
                if (free >= want) break;
                inv.setStack(i, net.minecraft.item.ItemStack.EMPTY);
                client.interactionManager.clickCreativeStack(net.minecraft.item.ItemStack.EMPTY, i < 9 ? 36 + i : i);
                free++;
                freed++;
            }
            // Main inventory first, the hotbar last: what the player put in hand stays longest.
            for (int k = 0; k < 36 && free < want; k++) {
                int i = k < 27 ? k + 9 : k - 27;
                net.minecraft.item.ItemStack st = inv.getStack(i);
                if (st.isEmpty()) continue;
                String id = net.minecraft.registry.Registries.ITEM.getId(st.getItem()).getPath();
                if (TIDY_KEEP.contains(id) || isFavorite(st)) continue;
                int slot = i < 9 ? 36 + i : i;
                if (creative) {
                    inv.setStack(i, net.minecraft.item.ItemStack.EMPTY);
                    client.interactionManager.clickCreativeStack(net.minecraft.item.ItemStack.EMPTY, slot);
                } else if (TIDY_JUNK.contains(id)) {
                    client.interactionManager.clickSlot(me.playerScreenHandler.syncId, slot, 1,
                            net.minecraft.screen.slot.SlotActionType.THROW, me);
                } else {
                    continue;
                }
                free++;
                freed++;
            }
            out.put("ok", free >= want);
            out.put("free", free);
            out.put("freed", freed);
            out.put("mode", creative ? "creative" : "survival");
            return out;
        }, Map.of("ok", false, "reason", "client thread timeout"));
    }

    /** Text of every sign within radius blocks (front and back), nearest first. Lets an agent
     *  learn place names ("Pink house", "Farm") instead of guessing from block colours. Reads
     *  block entities of the loaded chunks, so it costs nothing in world block lookups. */
    public List<Map<String, Object>> readSigns(int radius) {
        int r = Math.max(1, Math.min(radius, 64));
        return onClientThread(() -> {
            List<Map<String, Object>> out = new ArrayList<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.world == null) return out;
            int cx = me.getBlockX() >> 4, cz = me.getBlockZ() >> 4, cr = (r >> 4) + 1;
            for (int x = cx - cr; x <= cx + cr; x++) {
                for (int z = cz - cr; z <= cz + cr; z++) {
                    if (!client.world.getChunkManager().isChunkLoaded(x, z)) continue;
                    var chunk = client.world.getChunk(x, z);
                    for (var be : chunk.getBlockEntities().values()) {
                        if (!(be instanceof net.minecraft.block.entity.SignBlockEntity sign)) continue;
                        var pos = be.getPos();
                        double d = Math.sqrt(me.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                        if (d > r) continue;
                        String front = signLines(sign.getFrontText());
                        String back = signLines(sign.getBackText());
                        if (front.isEmpty() && back.isEmpty()) continue;
                        Map<String, Object> m = new HashMap<>();
                        m.put("pos", pos.getX() + "," + pos.getY() + "," + pos.getZ());
                        m.put("distance", Math.round(d * 10) / 10.0);
                        m.put("front", front);
                        m.put("back", back);
                        out.add(m);
                    }
                }
            }
            out.sort((a, b) -> Double.compare((Double) a.get("distance"), (Double) b.get("distance")));
            return out;
        }, List.of());
    }

    private static String signLines(net.minecraft.block.entity.SignText text) {
        StringBuilder sb = new StringBuilder();
        for (net.minecraft.text.Text line : text.getMessages(false)) {
            String l = line.getString().strip();
            if (l.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(l);
        }
        return sb.toString();
    }

    public Map<String, Object> getGameState() {
        return getGameState(true);
    }

    // Client-thread time spent building getGameState, per path ([0] with the bed scan, [1] without):
    // calls, total ns, max ns. Read by getGameStateCost().
    private static final long[][] GAME_STATE_COST = new long[2][3];

    /**
     * getGameState with the bed scan optional. includeBeds=true is exactly getGameState(). With
     * false the 81x81x17 bed scan (up to 111,537 block reads on the client thread) is skipped:
     * self, players and playerCount are the same fields, "beds" is ABSENT (not an empty list --
     * nothing was looked at) and "bedsIncluded": false says so. For frequent self/player polling.
     */
    public Map<String, Object> getGameState(boolean includeBeds) {
        return onClientThread(() -> {
            long t0 = System.nanoTime();
            Map<String, Object> r = gameStateOnClientThread(includeBeds);
            long ns = System.nanoTime() - t0;
            synchronized (GAME_STATE_COST) {
                long[] c = GAME_STATE_COST[includeBeds ? 0 : 1];
                c[0]++;
                c[1] += ns;
                c[2] = Math.max(c[2], ns);
            }
            return r;
        }, Map.of("inGame", false, "error", "client thread timeout"));
    }

    /** Read-only diagnostics: client-thread time of getGameState since launch, per path --
     *  {full:{calls, meanMs, maxMs}, noBeds:{calls, meanMs, maxMs}}. reset=true zeroes it after reading. */
    public Map<String, Object> getGameStateCost(boolean reset) {
        Map<String, Object> out = new HashMap<>();
        synchronized (GAME_STATE_COST) {
            String[] names = {"full", "noBeds"};
            for (int i = 0; i < 2; i++) {
                long[] c = GAME_STATE_COST[i];
                Map<String, Object> m = new HashMap<>();
                m.put("calls", c[0]);
                m.put("meanMs", c[0] == 0 ? 0.0 : c[1] / 1e6 / c[0]);
                m.put("maxMs", c[2] / 1e6);
                out.put(names[i], m);
                if (reset) java.util.Arrays.fill(c, 0L);
            }
        }
        return out;
    }

    private Map<String, Object> gameStateOnClientThread(boolean includeBeds) {
        {
            Map<String, Object> out = new HashMap<>();
            MinecraftClient client = MinecraftClient.getInstance();
            var me = client.player;
            if (me == null || client.world == null) { out.put("inGame", false); return out; }
            out.put("inGame", true);

            Map<String, Object> self = new HashMap<>();
            self.put("hp", me.getHealth());
            // Vanilla experience, as the client holds it (the HUD bar and the number above it):
            // level and progress through that level 0..1. No server meaning is assumed. (The total
            // is left out: the server does not recompute it on xp set, it read 19940 at level 7.)
            self.put("experienceLevel", me.experienceLevel);
            self.put("experienceProgress", me.experienceProgress);
            self.put("maxHp", me.getMaxHealth());
            self.put("armor", me.getArmor());
            // Hunger and saturation: below 18 food health does not regenerate, which a full
            // playthrough showed as hp frozen at 16.2 for five minutes of diamond mining -- and
            // there was no way to see why from outside.
            // The block being broken right now and how far along (0..1), or absent when not mining.
            // Lets an observer tell "standing still, digging" from "standing still, stuck".
            if (client.interactionManager != null && client.interactionManager.isBreakingBlock()) {
                int p = client.interactionManager.getBlockBreakingProgress();
                self.put("breakingProgress", p < 0 ? 0.0 : p / 10.0);
            }
            // Milliseconds since a block break last made progress (the signal UnstuckChain uses to
            // tell digging from being stuck); absent if nothing was ever mined.
            long lb = adris.altoclef.control.PlayerExtraController.lastBreakProgressMs;
            if (lb > 0) self.put("msSinceBreakProgress", System.currentTimeMillis() - lb);
            self.put("food", me.getHungerManager().getFoodLevel());
            self.put("saturation", me.getHungerManager().getSaturationLevel());
            self.put("pos", String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", me.getX(), me.getY(), me.getZ()));
            self.put("onGround", me.isOnGround());
            self.put("manualMs", adris.altoclef.util.agent.ElytraFlight.msSinceManual()); // the player steering by hand
            // WHICH WORLD AM I IN? There was no way to ask over py4j at all, which a playthrough
            // needs constantly -- overworld, nether, end are three different sets of rules, and an
            // agent that cannot tell them apart cannot plan across a portal. Found while writing the
            // first End course: the course had to infer the dimension from the bot's Y coordinate,
            // which is exactly the kind of guess a primitive is supposed to remove.
            self.put("dimension", adris.altoclef.util.helpers.WorldHelper.getCurrentDimension().toString());
            self.put("held", me.getMainHandStack().isEmpty() ? "empty"
                    : net.minecraft.registry.Registries.ITEM.getId(me.getMainHandStack().getItem()).toString());
            int blocks = 0;
            for (int i = 0; i < 36; i++) {
                var st = me.getInventory().getStack(i);
                if (st.getItem() instanceof net.minecraft.item.BlockItem) blocks += st.getCount();
            }
            self.put("blocks", blocks);
            // Rotation + motion + look-target: reading a stall means knowing whether the bot is
            // spinning, standing still, or staring at a block it cannot reach. Added 2026-09-10
            // so a stall capture can name the cause from position AND facing, not position alone.
            self.put("yaw", Math.round(me.getYaw() * 10.0f) / 10.0);
            self.put("pitch", Math.round(me.getPitch() * 10.0f) / 10.0);
            net.minecraft.util.math.Vec3d vel = me.getVelocity();
            self.put("vel", String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f", vel.x, vel.y, vel.z));
            var ct = client.crosshairTarget;
            if (ct instanceof net.minecraft.util.hit.BlockHitResult bhr
                    && ct.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
                net.minecraft.util.math.BlockPos lookPos = bhr.getBlockPos();
                self.put("lookingAt", net.minecraft.registry.Registries.BLOCK.getId(
                        client.world.getBlockState(lookPos).getBlock()).getPath()
                        + "@" + lookPos.getX() + "," + lookPos.getY() + "," + lookPos.getZ());
            } else {
                self.put("lookingAt", ct == null ? "none" : ct.getType().toString());
            }
            // Creative or survival changes what the agent can do (no drops from mined blocks in
            // creative, items come from the creative inventory instead).
            if (client.interactionManager != null && client.interactionManager.getCurrentGameMode() != null) {
                self.put("gameMode", client.interactionManager.getCurrentGameMode().name().toLowerCase(java.util.Locale.ROOT));
            }
            self.put("flying", adris.altoclef.multiversion.entity.LivingEntityVer.isGliding(me));
            self.put("inWater", adris.altoclef.util.agent.SwimToShore.inWater(me));
            self.put("name", me.getName().getString()); // which client this is, with two running
            out.put("self", self);

            List<Map<String, Object>> players = new ArrayList<>();
            for (net.minecraft.entity.player.PlayerEntity p : client.world.getPlayers()) {
                if (p == me) continue;
                double dx = me.getX() - p.getX(), dy = me.getY() - p.getY(), dz = me.getZ() - p.getZ();
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                Map<String, Object> pm = new HashMap<>();
                pm.put("name", p.getName().getString());
                pm.put("pos", String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", p.getX(), p.getY(), p.getZ()));
                pm.put("distance", String.format(java.util.Locale.ROOT, "%.1f", dist));
                pm.put("hp", p.getHealth());          // visible for tracked players
                pm.put("sprinting", p.isSprinting());
                pm.put("gliding", adris.altoclef.multiversion.entity.LivingEntityVer.isGliding(p));
                pm.put("hovering", adris.altoclef.util.agent.CreativeWingman.hovering(client, p));
                players.add(pm);
            }
            players.sort((a, b) -> Double.compare(
                    Double.parseDouble((String) a.get("distance")),
                    Double.parseDouble((String) b.get("distance"))));
            out.put("players", players);
            out.put("playerCount", players.size());

            if (!includeBeds) {
                out.put("bedsIncluded", false);
                return out;
            }
            // bed scan (bedwars perception) — nearest bed blocks in a radius, so
            // the agent knows where to attack (enemy bed) / defend (own bed)
            List<Map<String, Object>> beds = new ArrayList<>();
            net.minecraft.util.math.BlockPos base = me.getBlockPos();
            int R = 40;
            for (int dx = -R; dx <= R && beds.size() < 8; dx += 1) {
                for (int dz = -R; dz <= R && beds.size() < 8; dz += 1) {
                    for (int dy = -8; dy <= 8; dy++) {
                        net.minecraft.util.math.BlockPos bp = base.add(dx, dy, dz);
                        if (client.world.getBlockState(bp).getBlock() instanceof net.minecraft.block.BedBlock) {
                            // count once per bed: skip the FOOT if its HEAD neighbour
                            // is also a bed (already will be / was reported)
                            try {
                                var st = client.world.getBlockState(bp);
                                if (st.get(net.minecraft.block.BedBlock.PART) == net.minecraft.block.enums.BedPart.FOOT) {
                                    var facing = st.get(net.minecraft.block.HorizontalFacingBlock.FACING);
                                    if (client.world.getBlockState(bp.offset(facing)).getBlock()
                                            instanceof net.minecraft.block.BedBlock) break;
                                }
                            } catch (Exception ignored) {}
                            Map<String, Object> bm = new HashMap<>();
                            bm.put("pos", bp.getX() + "," + bp.getY() + "," + bp.getZ());
                            bm.put("distance", String.format(java.util.Locale.ROOT, "%.1f", Math.sqrt(dx * dx + dy * dy + dz * dz)));
                            beds.add(bm);
                            break;
                        }
                    }
                }
            }
            beds.sort((a, b) -> Double.compare(
                    Double.parseDouble((String) a.get("distance")),
                    Double.parseDouble((String) b.get("distance"))));
            out.put("beds", beds);
            return out;
        }
    }

    /** Bed / point defense (TODO 6.4): wall up the target cell by placing
     *  blocks on its exposed sides + top (a protective shell), covering every
     *  cell currently in reach. Returns which cells were placed and which
     *  remain (out of reach — reposition and call again, or the cognitive
     *  agent / tungsten pathfinder walks around to finish the shell). Reuses
     *  placeBlockAt so the placing logic stays single-source. */
    public Map<String, Object> buildDefenseAround(int x, int y, int z) {
        Map<String, Object> out = new HashMap<>();
        // shell = 4 horizontal neighbours + top, at the bed cell and one above
        // (beds are ~1 tall; covering y and y+1 sides blocks approach + top)
        java.util.List<int[]> shell = new java.util.ArrayList<>();
        for (int dy = 0; dy <= 1; dy++) {
            shell.add(new int[]{x + 1, y + dy, z});
            shell.add(new int[]{x - 1, y + dy, z});
            shell.add(new int[]{x, y + dy, z + 1});
            shell.add(new int[]{x, y + dy, z - 1});
        }
        shell.add(new int[]{x, y + 2, z}); // roof
        java.util.List<String> placed = new java.util.ArrayList<>();
        java.util.List<String> remaining = new java.util.ArrayList<>();
        for (int[] c : shell) {
            Map<String, Object> r = placeBlockAt(c[0], c[1], c[2]);
            String tag = c[0] + "," + c[1] + "," + c[2];
            if (Boolean.TRUE.equals(r.get("ok")) && Boolean.TRUE.equals(r.get("placed"))) {
                placed.add(tag);
            } else if ("target not replaceable (already occupied)".equals(r.get("reason"))) {
                placed.add(tag); // already solid — counts as covered
            } else {
                remaining.add(tag);
            }
        }
        out.put("ok", true);
        out.put("placed", placed);
        out.put("remaining", remaining);
        out.put("complete", remaining.isEmpty());
        return out;
    }

    /** Inventory capacity + material accounting (TODO 7.3). free = empty main
     *  slots (0-35); blockCount = total placeable blocks; per-item counts of
     *  block stacks so a builder can plan without over-promising. */
    public Map<String, Object> inventorySpace() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var player = MinecraftClient.getInstance().player;
            if (player == null) { out.put("ok", false); return out; }
            var inv = player.getInventory();
            int free = 0, blockTotal = 0;
            Map<String, Integer> blocks = new HashMap<>();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getStack(i);
                if (st.isEmpty()) { free++; continue; }
                if (st.getItem() instanceof net.minecraft.item.BlockItem) {
                    blockTotal += st.getCount();
                    String id = net.minecraft.registry.Registries.ITEM.getId(st.getItem()).toString();
                    blocks.merge(id, st.getCount(), Integer::sum);
                }
            }
            out.put("ok", true);
            out.put("freeSlots", free);
            out.put("totalSlots", 36);
            out.put("blockCount", blockTotal);
            out.put("blocks", blocks);
            return out;
        }, Map.of("ok", false, "error", "client thread timeout"));
    }

    /**
     * Read-only: the server's tab list (PlayerListEntry) with each player's vanilla scoreboard team,
     * exactly as the server sent it -- the data vanilla itself uses for name colours and friendly
     * fire. Nothing is inferred: no armour colour, no name-colour guessing. A player the server put
     * in no team has {@code team = null, teamState = "none"}; that means "the server said nothing",
     * not "enemy". Returns {ok, self:{name, uuid, team...}, players:[{name, uuid, self, gameMode,
     * tabName (the server's tab display text or null), loaded (an entity is in render range),
     * teamState, team:{name, displayName, color, prefix, suffix, friendlyFire, seeFriendlyInvisibles}
     * or null, sameTeamAsSelf (true/false, null when either side has no team)}], count}.
     * Names sorted; at most {@code limit} rows (1-256, default 64 when <= 0).
     */
    public Map<String, Object> getPlayerTeams(int limit) {
        int cap = limit <= 0 ? 64 : Math.min(limit, 256);
        return onClientThread(() -> {
            MinecraftClient client = MinecraftClient.getInstance();
            Map<String, Object> out = new HashMap<>();
            if (client.getNetworkHandler() == null || client.world == null || client.player == null) {
                out.put("ok", false);
                out.put("error", "not in a world");
                return out;
            }
            String selfName = client.player.getName().getString();
            net.minecraft.scoreboard.Team selfTeam = client.player.getScoreboardTeam();
            Map<String, Object> self = new HashMap<>();
            self.put("name", selfName);
            self.put("uuid", client.player.getUuid().toString());
            self.put("teamState", selfTeam == null ? "none" : "assigned");
            self.put("team", teamInfo(selfTeam));
            List<Map<String, Object>> players = new ArrayList<>();
            for (net.minecraft.client.network.PlayerListEntry e : client.getNetworkHandler().getPlayerList()) {
                var prof = e.getProfile();
                //#if MC >= 12111
                //$$ String name = prof.name();
                //$$ java.util.UUID id = prof.id();
                //#else
                String name = prof.getName();
                java.util.UUID id = prof.getId();
                //#endif
                net.minecraft.scoreboard.Team t = e.getScoreboardTeam();
                Map<String, Object> pm = new HashMap<>();
                pm.put("name", name);
                pm.put("uuid", id == null ? null : id.toString());
                pm.put("self", id != null && id.equals(client.player.getUuid()));
                pm.put("gameMode", e.getGameMode() == null ? null
                        : e.getGameMode().name().toLowerCase(java.util.Locale.ROOT));
                pm.put("tabName", e.getDisplayName() == null ? null : e.getDisplayName().getString());
                pm.put("loaded", id != null && client.world.getPlayerByUuid(id) != null);
                pm.put("teamState", t == null ? "none" : "assigned");
                pm.put("team", teamInfo(t));
                pm.put("sameTeamAsSelf", t == null || selfTeam == null ? null : t.isEqual(selfTeam));
                players.add(pm);
            }
            players.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
            int total = players.size();
            if (players.size() > cap) players = new ArrayList<>(players.subList(0, cap));
            out.put("ok", true);
            out.put("self", self);
            out.put("players", players);
            out.put("count", total);
            return out;
        }, Map.of("ok", false, "error", "client thread timeout"));
    }

    private static Map<String, Object> teamInfo(net.minecraft.scoreboard.Team t) {
        if (t == null) return null;
        Map<String, Object> m = new HashMap<>();
        m.put("name", t.getName());
        m.put("displayName", t.getDisplayName().getString());
        m.put("color", t.getColor().getName());          // the server's team colour setting
        m.put("prefix", t.getPrefix().getString());
        m.put("suffix", t.getSuffix().getString());
        m.put("friendlyFire", t.isFriendlyFireAllowed());
        m.put("seeFriendlyInvisibles", t.shouldShowFriendlyInvisibles());
        return m;
    }

    /** Is the in-game voice chat (Plasmo/SVC) connected on this server? */
    public boolean isVoiceChatConnected() {
        return AltoclefVoicechat.VOICE_CONNECTED;
    }

    /** What is under my crosshair right now (block or entity). */
    public Map<String, Object> getCrosshairTarget() {
        return onClientThread(() -> {
            Map<String, Object> out = new HashMap<>();
            var hit = MinecraftClient.getInstance().crosshairTarget;
            if (hit == null) { out.put("type", "none"); return out; }
            out.put("type", hit.getType().toString());
            if (hit instanceof net.minecraft.util.hit.BlockHitResult bhr) {
                out.put("block", MinecraftClient.getInstance().world
                        .getBlockState(bhr.getBlockPos()).getBlock().getName().getString());
                out.put("pos", bhr.getBlockPos().toShortString());
                // Added: which face the crosshair is on (a block placed now goes to pos + side) and
                // where exactly, for face-oriented tools.
                out.put("side", bhr.getSide().asString());
                var hp = bhr.getPos();
                out.put("hitPos", String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", hp.x, hp.y, hp.z));
                var adj = bhr.getBlockPos().offset(bhr.getSide());
                out.put("placeCell", adj.getX() + "," + adj.getY() + "," + adj.getZ());
            } else if (hit instanceof net.minecraft.util.hit.EntityHitResult ehr) {
                out.put("entity", ehr.getEntity().getName().getString());
            }
            return out;
        }, Map.of("type", "error"));
    }
}
