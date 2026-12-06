package com.jev.stream.test;

/**
 * 纯 JVM 测试入口。
 *
 * 这里只编译/运行与 Android 无关的核心层，既是功能验证，
 * 也是一道架构约束：如果有人把 Android 依赖写进判断层，这一步会直接编译失败。
 */
public final class Main {

    public static void main(String[] args) throws Exception {
        System.out.println("JEV-Stream 2.2 core test suite");
        System.out.println("(pure JVM, no Android runtime)");

        AudioTests.run();
        VerifyTests.run();
        ContextTests.run();
        GateTests.run();
        MtTests.run();
        PipelineTests.run();

        T.summary();
        if (T.failures() > 0) {
            System.exit(1);
        }
    }
}
