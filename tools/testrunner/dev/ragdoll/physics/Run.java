package dev.ragdoll.physics;

/**
 * Runs the JUnit-annotated methods of a test class without Gradle's test worker (which fails under
 * this instance's Chinese folder name). Usage: Run <class> [method]. Exit code = number of failures.
 */
public class Run {
    public static void main(String[] a) throws Exception {
        int fail = 0;
        Class<?> cls = Class.forName(a[0]);
        for (var m : cls.getDeclaredMethods()) {
            if (m.getAnnotation(org.junit.jupiter.api.Test.class) == null) continue;
            if (a.length > 1 && !m.getName().equals(a[1])) continue;
            m.setAccessible(true);
            var ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            try {
                m.invoke(ctor.newInstance());
                System.out.println("PASS " + m.getName());
            } catch (java.lang.reflect.InvocationTargetException e) {
                fail++;
                System.out.println("FAIL " + m.getName() + ": " + e.getCause());
            }
        }
        System.exit(fail);
    }
}
