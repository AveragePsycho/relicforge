package snownee.jade.api.callback;

import net.minecraft.world.phys.HitResult;
import snownee.jade.api.Accessor;

public interface JadeRayTraceCallback {
    Accessor<?> onRayTrace(HitResult hitResult, Accessor<?> accessor, Accessor<?> originalAccessor);
}
