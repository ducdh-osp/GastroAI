package vn.gastroai.be.application.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

/** One generation's cancellation scope; never shared with another request or patient. */
public final class GenerationCancellation implements AutoCloseable {
    private static final ThreadLocal<GenerationCancellation> CURRENT = new ThreadLocal<>();
    private final List<Runnable> hooks = new ArrayList<>();
    private volatile boolean cancelled;
    private Thread worker;

    public synchronized void bind() {
        worker = Thread.currentThread();
        CURRENT.set(this);
        check();
    }

    public static GenerationCancellation current() { return CURRENT.get(); }

    public static void checkpoint() {
        GenerationCancellation scope = CURRENT.get();
        if (scope != null) scope.check();
    }

    public void check() {
        if (cancelled) throw new CancellationException("Chat generation superseded");
    }

    public boolean isCancelled() { return cancelled; }

    public synchronized AutoCloseable onCancel(Runnable hook) {
        if (cancelled) hook.run();
        else hooks.add(hook);
        return () -> { synchronized (this) { hooks.remove(hook); } };
    }

    public void cancel() {
        List<Runnable> pending;
        synchronized (this) {
            if (cancelled) return;
            cancelled = true;
            pending = List.copyOf(hooks);
            hooks.clear();
            if (worker != null) worker.interrupt();
        }
        pending.forEach(Runnable::run);
    }

    /** Clear interrupt before persisting the interrupted answer in a fresh transaction. */
    @Override public synchronized void close() {
        CURRENT.remove();
        worker = null;
        hooks.clear();
        if (cancelled) Thread.interrupted();
    }
}
