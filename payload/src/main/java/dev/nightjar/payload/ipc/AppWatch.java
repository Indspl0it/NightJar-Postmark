package dev.nightjar.payload.ipc;

/**
 * Watches the liveness binder that the app returns from {@code hello}.
 *
 * <p>Thread: {@link #watch} runs on the IPC worker; {@code onDeath} runs on a binder thread and must only set a flag.
 */
public interface AppWatch {

    /**
     * Links {@code onDeath} to the death of {@code binder}.
     *
     * @return false when {@code binder} is not a binder or the app process is already stopped
     */
    boolean watch(Object binder, Runnable onDeath);
}
