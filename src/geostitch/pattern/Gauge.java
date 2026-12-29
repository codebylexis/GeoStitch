package geostitch.pattern;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A measured swatch, such as "20 sc x 22 rows = 10cm". Sizes are in centimeters. */
public record Gauge(String text, double stitchWidth, double rowHeight) {
    private static final String NUMBER = "(\\d+(?:\\.\\d+)?)";
    private static final Pattern SWATCH = Pattern.compile(NUMBER + "\\s*(?:sc|sts?|stitch(?:es)?)?\\s*[x×,]\\s*"
            + NUMBER + "\\s*(?:rows?|r)?\\s*=\\s*(\\S.*)");
    private static final Pattern LENGTH = Pattern.compile(NUMBER + "\\s*(cm|mm|m|inch(?:es)?|in|\")");

    /** A length with the unit it was given in. */
    public record Length(double centimeters, boolean inches) {}

    public static Gauge parse(String text) {
        Matcher matcher = SWATCH.matcher(text.trim().toLowerCase(Locale.ROOT));
        if (matcher.matches()) {
            double stitches = Double.parseDouble(matcher.group(1));
            double rows = Double.parseDouble(matcher.group(2));
            double size = parseLength(matcher.group(3)).centimeters;
            if (stitches > 0 && rows > 0) return new Gauge(text.trim(), size / stitches, size / rows);
        }
        throw new IllegalArgumentException("Not a valid gauge: \"" + text
                + "\". Write it like \"20 sc x 22 rows = 10cm\"");
    }

    public static Length parseLength(String text) {
        Matcher matcher = LENGTH.matcher(text.trim().toLowerCase(Locale.ROOT));
        if (matcher.matches()) {
            double number = Double.parseDouble(matcher.group(1));
            double unit = switch (matcher.group(2)) {
                case "mm" -> 0.1;
                case "cm" -> 1;
                case "m" -> 100;
                default -> 2.54;
            };
            if (number > 0) return new Length(number * unit, unit == 2.54);
        }
        throw new IllegalArgumentException("Not a valid length: \"" + text + "\". Write it like 15cm or 6in");
    }
}
