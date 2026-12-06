import java.math.BigDecimal;
import net.sprocketgames.mainframe.core.NumberText;

public final class NumberTextTest {
    public static void main(String[] args) {
        check(NumberText.compact(BigDecimal.valueOf(200,1)).equals("20"),"compact 20.0");
        check(NumberText.compact(BigDecimal.valueOf(2,1)).equals("0.2"),"fractional decimal");
        check(NumberText.compact(BigDecimal.valueOf(2,-1)).equals("20"),"positive exponent");
        check(NumberText.compact(BigDecimal.valueOf(123456789,-4)).equals("1234567890000"),"large decimal");
        check(NumberText.plain(new BigDecimal("20.0")).equals("20.0"),"fixed decimal places");
    }

    private static void check(boolean condition,String label) {
        if(!condition)throw new AssertionError(label);
    }
}
