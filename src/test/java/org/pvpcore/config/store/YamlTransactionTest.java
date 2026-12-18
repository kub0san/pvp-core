package org.pvpcore.config.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

// Phase 2 is forced to fail by making the second target a directory, which the atomic move
// cannot replace on any platform (a read-only file relies on Windows rename semantics and
// passes for root on Linux CI).
class YamlTransactionTest {

    @TempDir Path dir;

    @Test
    void throwingEditInPhase1ChangesNoFile() throws Exception {
        Path a = dir.resolve("a.yml"); Files.writeString(a, "x: 1\n");
        Path b = dir.resolve("b.yml"); Files.writeString(b, "y: 2\n");
        YamlTransaction tx = new YamlTransaction()
                .edit(a, y -> y.set("x", 99))
                .edit(b, y -> { throw new IllegalStateException("boom"); });
        // commit() wraps a phase-1 runtime failure in IOException; the cause is preserved.
        IOException failure = assertThrows(IOException.class, tx::commit);
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals("x: 1\n", Files.readString(a));
        assertEquals("y: 2\n", Files.readString(b));
    }

    /** Second target is a directory: phase 2's atomic replace fails after file 1 was replaced. */
    private Path dirSecond() throws Exception {
        Path b = dir.resolve("b.yml"); Files.createDirectory(b);
        return b;
    }

    @Test
    void failureOnSecondFileRestoresFirst() throws Exception {
        Path a = dir.resolve("a.yml"); Files.writeString(a, "x: 1\n");
        Path b = dirSecond();
        YamlTransaction tx = new YamlTransaction()
                .edit(a, y -> y.set("x", 99))
                .edit(b, y -> y.set("y", 3));
        assertThrows(Exception.class, tx::commit);
        assertEquals("x: 1\n", Files.readString(a));
    }

    @Test
    void newFileDeletedOnRollback() throws Exception {
        Path a = dir.resolve("new.yml");
        Path b = dirSecond();
        YamlTransaction tx = new YamlTransaction()
                .edit(a, y -> y.set("x", 1))
                .edit(b, y -> y.set("y", 3));
        assertThrows(Exception.class, tx::commit);
        assertFalse(Files.exists(a));
    }

    /** #85: a malformed module config must abort the transaction, never be rewritten near-empty. */
    @Test
    void malformedYamlIsRefusedAndNoFileChanges() throws Exception {
        Path good = dir.resolve("good.yml");
        Path broken = dir.resolve("broken.yml");
        Files.writeString(good, "x: 1\n");
        String brokenText = "y: [unclosed\n";
        Files.writeString(broken, brokenText);

        YamlTransaction tx = new YamlTransaction()
                .edit(good, y -> y.set("x", 99))
                .edit(broken, y -> y.set("y", 2));

        assertThrows(IOException.class, tx::commit);
        assertEquals("x: 1\n", Files.readString(good), "the valid file must not be half-applied");
        assertEquals(brokenText, Files.readString(broken), "the malformed file must survive untouched");
    }

    @Test
    void duplicateEditOfTheSameFileIsRejected(@TempDir Path dir) {
        Path a = dir.resolve("a.yml");
        YamlTransaction tx = new YamlTransaction().editText(a, current -> current);
        assertThrows(IllegalArgumentException.class, () -> tx.editText(a, current -> current));
    }

    @Test
    void textEditFailureChangesNoFile(@TempDir Path dir) throws IOException {
        Path a = dir.resolve("a.yml");
        Path b = dir.resolve("b.yml");
        String aText = "x: 1 # keep me\n";
        Files.writeString(a, aText);
        Files.writeString(b, "y: 2\n");

        YamlTransaction tx = new YamlTransaction()
                .editText(a, current -> "x: 9 # keep me\n")
                .editText(b, current -> { throw new IOException("refused"); });

        assertThrows(IOException.class, tx::commit);
        assertEquals(aText, Files.readString(a));
    }

    @Test
    void textEditRoundTripsWithCommentsIntact(@TempDir Path dir) throws IOException {
        Path a = dir.resolve("a.yml");
        Files.writeString(a, "# header\nx: 1 # keep me\n");

        new YamlTransaction()
                .editText(a, current -> current.replace("x: 1", "x: 9"))
                .commit();

        assertEquals("# header\nx: 9 # keep me\n", Files.readString(a));
    }
}
