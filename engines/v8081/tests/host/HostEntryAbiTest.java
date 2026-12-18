import com.luckycry.blackearstud.host.BlackEarStudEntry;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests the real entry class with compile-only host substitutes, not WeChat. */
public final class HostEntryAbiTest {
    static int checks;
    static void check(boolean value) { if (!value) throw new AssertionError("ABI check " + checks); checks++; }
    public static void main(String[] args) {
        BlackEarStudEntry.parentGroup = String.class;
        BlackEarStudEntry.frontItem = Integer.class;
        BlackEarStudEntry row = new BlackEarStudEntry(null);
        check("BlackEarStud_Main_Entry_v1".equals(row.Q7()));
        check("黑耳钉".equals(row.S7()));
        check(row.T7() == 0x7f105242);
        check(row.P7() == 1);
        check(row.b8() == 1);
        check(row.U7() == String.class);
        check(row.R7().a == String.class);
        check(row.R7().b == Integer.class);
        BlackEarStudEntry.frontItem = Long.class;
        check(row.R7().b == Long.class);
        AtomicInteger clicks = new AtomicInteger();
        BlackEarStudEntry.onOpen = context -> { check(context == null); clicks.incrementAndGet(); };
        row.g8(null, null, 0);
        check(clicks.get() == 1);
        BlackEarStudEntry.onOpen = null;
        row.g8(null, null, 0);
        check(clicks.get() == 1);
        check(row instanceof fb4.f);
        System.out.println("PASS " + checks + " real-entry JVM ABI checks (host substitutes, not WeChat)");
    }
}
