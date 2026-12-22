package androidx.core.app;

/** Compile-time ABI only; never included in the helper DEX. */
public class CoreComponentFactory extends android.app.AppComponentFactory {
    @Override public android.app.Application instantiateApplication(ClassLoader loader, String name)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        return super.instantiateApplication(loader, name);
    }
}
