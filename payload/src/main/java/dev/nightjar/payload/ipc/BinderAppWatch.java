package dev.nightjar.payload.ipc;

import android.os.IBinder;

/** {@link AppWatch} on {@link IBinder#linkToDeath}. Never throws. */
public final class BinderAppWatch implements AppWatch {

    @Override
    public boolean watch(Object binder, final Runnable onDeath) {
        if (!(binder instanceof IBinder) || onDeath == null) return false;
        try {
            ((IBinder) binder).linkToDeath(new IBinder.DeathRecipient() {
                @Override
                public void binderDied() {
                    try {
                        onDeath.run();
                    } catch (Throwable ignored) {
                        // Fail open: a lost death signal only leaves the session to the next call.
                    }
                }
            }, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
