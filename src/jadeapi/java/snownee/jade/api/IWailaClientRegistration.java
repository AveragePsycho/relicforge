package snownee.jade.api;

import snownee.jade.api.callback.JadeRayTraceCallback;

public interface IWailaClientRegistration {
    void addRayTraceCallback(int priority, JadeRayTraceCallback callback);

    BlockAccessor.Builder blockAccessor();
}
