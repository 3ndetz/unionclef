"""Run in the isolated flat client. Probe explicit areas across a push, updates and pop.

Usage from the repo root with tester1 idle in the Overworld:
    docker exec -i uctest-mc-tester1 python3 - < deploy/runner/explicit_area_test.py

No world edits, saved settings or permanent Py4J commands. Temporary changes run
on the client thread. Restore the original list even if a check fails.
"""
from py4j.java_gateway import GatewayParameters, JavaGateway


def check(gateway):
    j = gateway.jvm
    cls = j.java.lang.Class.forName
    a = j.adris.altoclef.AltoClef.getInstance()
    b = a.getBehaviour()
    settings = a.getModSettings()
    policy = a.getExtraBaritoneSettings()
    mc = j.net.minecraft.class_310.method_1551()
    if a.getPlayer() is None or j.adris.altoclef.util.helpers.WorldHelper.getCurrentDimension().name() != "OVERWORLD":
        raise RuntimeError("Run on the flat stand in the Overworld")

    # A direct gateway call runs on a separate thread. Bind the operation
    # and wait for Minecraft to apply it before sampling both hooks.
    def run(handle):
        runnable = j.java.lang.invoke.MethodHandleProxies.asInterfaceInstance(cls("java.lang.Runnable"), handle)
        future = j.java.util.concurrent.FutureTask(runnable, True)
        mc.execute(future)
        future.get(20, j.java.util.concurrent.TimeUnit.SECONDS)

    lookup = j.java.lang.invoke.MethodHandles.lookup()

    def update(name, predicate=None):
        params = gateway.new_array(j.java.lang.Class, int(predicate is not None))
        if predicate is not None:
            params[0] = cls("java.util.function.Predicate")
        handle = lookup.unreflect(b.getClass().getMethod(name, params)).bindTo(b)
        run(handle if predicate is None else handle.bindTo(predicate))

    field = settings.getClass().getDeclaredField("areasToProtect")
    field.setAccessible(True)
    original = field.get(settings)
    setter = lookup.unreflectSetter(field).bindTo(settings)
    positions = [j.net.minecraft.class_2338(x, 68, 0) for x in (4, 5, 6)]
    explicit, temporary, _ = positions
    area = j.adris.altoclef.util.BlockRange(explicit, explicit, j.adris.altoclef.util.Dimension.OVERWORLD)
    updated = j.java.util.ArrayList(original)
    updated.add(area)
    hooks = cls("kaptainwutax.tungsten.TungstenModDataContainer")
    can_break = hooks.getField("canBreakHook").get(None)
    can_place = hooks.getField("canPlaceHook").get(None)

    def verify(stage, breaks, places):
        results = []
        for pos in positions:
            deny = (policy.shouldAvoidBreaking(pos), policy.shouldAvoidPlacingAt(pos))
            hooks_deny = (not can_break.test(pos), not can_place.test(pos))
            if hooks_deny != deny:
                raise RuntimeError(f"{stage} hooks disagree with behaviour {hooks_deny} vs {deny}")
            results.append(deny)
        print(stage, results, flush=True)
        if results != list(zip(breaks, places)):
            raise RuntimeError(f"Incorrect protection at {stage}")

    clear = [False] * 3
    permanent = [True, False, False]
    both = [True, True, False]
    verify("initial", clear, clear)
    try:
        run(setter.bindTo(updated))
        verify("area", permanent, permanent)
        update("push")
        try:
            avoid = j.java.util.function.Predicate.isEqual(temporary)
            update("avoidBlockPlacing", avoid)
            verify("after place", permanent, both)
            update("avoidBlockBreaking", avoid)
            verify("after break", both, both)
        finally:
            update("pop")
        verify("after pop", permanent, permanent)
    finally:
        run(setter.bindTo(original))
    verify("restored", clear, clear)


if __name__ == "__main__":
    gateway = JavaGateway(gateway_parameters=GatewayParameters(port=25333, auto_convert=True))
    try:
        check(gateway)
    finally:
        gateway.close()
