import java.awt.BasicStroke;
import java.awt.geom.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Scanner;

/** Expands the editable centerlines into closed, unioned contours for one weight. */
class Outline {
    private static Area outline(String commands, float weight) {
        Path2D path = new Path2D.Double();
        Area dots = new Area();
        try (Scanner s = new Scanner(commands.replaceAll("([MLCQZD])", " $1 "))) {
            s.useLocale(Locale.ROOT);
            while (s.hasNext()) {
                switch (s.next()) {
                    case "M": path.moveTo(s.nextDouble(), s.nextDouble()); break;
                    case "L": path.lineTo(s.nextDouble(), s.nextDouble()); break;
                    case "Q": path.quadTo(s.nextDouble(), s.nextDouble(), s.nextDouble(), s.nextDouble()); break;
                    case "C": path.curveTo(s.nextDouble(), s.nextDouble(), s.nextDouble(), s.nextDouble(), s.nextDouble(), s.nextDouble()); break;
                    case "Z": path.closePath(); break;
                    case "D":
                        double x = s.nextDouble(), y = s.nextDouble();
                        double size = weight * (s.hasNextDouble() ? s.nextDouble() : 1.12);
                        dots.add(new Area(new Ellipse2D.Double(x-size/2, y-size/2, size, size)));
                        break;
                    default: throw new IllegalArgumentException(commands);
                }
            }
        }
        BasicStroke stroke = new BasicStroke(weight, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND);
        dots.add(new Area(stroke.createStrokedShape(path)));
        return dots;
    }

    public static void main(String[] args) throws IOException {
        float weight = Float.parseFloat(args[0]);
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String commands;
        while ((commands = input.readLine()) != null) {
            PathIterator it = outline(commands, weight).getPathIterator(AffineTransform.getScaleInstance(10, 10));
            StringBuilder result = new StringBuilder();
            double[] points = new double[6];
            int[] count = {2, 2, 4, 6, 0};
            while (!it.isDone()) {
                int type = it.currentSegment(points);
                result.append("MLQCZ".charAt(type));
                for (int i = 0; i < count[type]; i++) result.append(' ').append(Math.round(points[i]));
                it.next();
            }
            System.out.println(result);
        }
    }
}
