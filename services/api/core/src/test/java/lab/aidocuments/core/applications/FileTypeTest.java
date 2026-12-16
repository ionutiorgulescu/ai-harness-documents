package lab.aidocuments.core.applications;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FileTypeTest {

    private static byte[] bytes(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return bytes;
    }

    @Test
    void a_pdf_jpeg_and_png_are_known_by_their_first_bytes() {
        assertThat(FileType.detect("%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1)))
                .isEqualTo(FileType.PDF);
        assertThat(FileType.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10, 'J', 'F')))
                .isEqualTo(FileType.JPEG);
        assertThat(FileType.detect(bytes(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')))
                .isEqualTo(FileType.PNG);
    }

    @Test
    void anything_else_is_none_of_ours() {
        assertThat(FileType.detect("PK\u0003\u0004 a zip".getBytes(StandardCharsets.ISO_8859_1)))
                .isNull();
        assertThat(FileType.detect("%PD".getBytes(StandardCharsets.ISO_8859_1))).isNull(); // too short
        assertThat(FileType.detect(new byte[0])).isNull();
    }

    @Test
    void a_case_types_media_types_map_to_file_types() {
        assertThat(FileType.ofMediaType("image/png")).isEqualTo(FileType.PNG);
        assertThat(FileType.ofMediaType("text/plain")).isNull();
    }
}
