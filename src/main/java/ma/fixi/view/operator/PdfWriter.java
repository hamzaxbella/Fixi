package ma.fixi.view.operator;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Écrit un PDF minimal (norme PDF 1.4) dont chaque page A4 est une image JPEG pleine page.
 * Suffisant pour des rapports imprimables sans ajouter de dépendance au projet.
 */
public final class PdfWriter {

    private static final double A4_W = 595.28;
    private static final double A4_H = 841.89;

    private PdfWriter() {
    }

    /** Une page : image JPEG et ses dimensions en pixels. */
    public record Page(byte[] jpeg, int width, int height) {
    }

    public static long write(Path file, String title, List<Page> pages) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        write(out, "%PDF-1.4\n%âãÏÓ\n");

        int n = pages.size();
        // Objets : 1 catalogue, 2 arbre des pages, 3 infos, puis 3 objets par page (page, contenu, image).
        int firstPage = 4;
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) {
            kids.append(firstPage + i * 3).append(" 0 R ");
        }
        offsets.add(out.size());
        write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        offsets.add(out.size());
        write(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids.toString().trim() + "] /Count " + n + " >>\nendobj\n");
        offsets.add(out.size());
        write(out, "3 0 obj\n<< /Title " + pdfString(title) + " /Producer (Fixi - portail operateur) >>\nendobj\n");

        for (int i = 0; i < n; i++) {
            Page p = pages.get(i);
            int pageObj = firstPage + i * 3;
            int contentObj = pageObj + 1;
            int imageObj = pageObj + 2;
            offsets.add(out.size());
            write(out, pageObj + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + A4_W + " " + A4_H + "]"
                    + " /Resources << /XObject << /Im" + i + " " + imageObj + " 0 R >> >>"
                    + " /Contents " + contentObj + " 0 R >>\nendobj\n");
            String content = "q " + A4_W + " 0 0 " + A4_H + " 0 0 cm /Im" + i + " Do Q\n";
            offsets.add(out.size());
            write(out, contentObj + " 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content
                    + "endstream\nendobj\n");
            offsets.add(out.size());
            write(out, imageObj + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + p.width() + " /Height "
                    + p.height() + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
                    + p.jpeg().length + " >>\nstream\n");
            out.write(p.jpeg());
            write(out, "\nendstream\nendobj\n");
        }

        int xref = out.size();
        int count = offsets.size() + 1;
        StringBuilder sb = new StringBuilder("xref\n0 " + count + "\n0000000000 65535 f \n");
        for (int off : offsets) {
            sb.append(String.format("%010d 00000 n \n", off));
        }
        sb.append("trailer\n<< /Size ").append(count).append(" /Root 1 0 R /Info 3 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        write(out, sb.toString());

        try (OutputStream os = Files.newOutputStream(file)) {
            out.writeTo(os);
        }
        return out.size();
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    /** Chaîne PDF en UTF-16BE (accents corrects dans les propriétés du document). */
    private static String pdfString(String s) {
        StringBuilder hex = new StringBuilder("<FEFF");
        for (char c : s.toCharArray()) {
            hex.append(String.format("%04X", (int) c));
        }
        return hex.append('>').toString();
    }
}
