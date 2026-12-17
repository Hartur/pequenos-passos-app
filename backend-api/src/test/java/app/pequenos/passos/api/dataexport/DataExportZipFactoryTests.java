package app.pequenos.passos.api.dataexport;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class DataExportZipFactoryTests {
    @Test
    void escapesUserTypedTextThatSpreadsheetsWouldReadAsFormula() {
        assertThat(DataExportZipFactory.text("=SOMA(A1)")).isEqualTo("'=SOMA(A1)");
        assertThat(DataExportZipFactory.text("+55")).isEqualTo("'+55");
        assertThat(DataExportZipFactory.text("-nota")).isEqualTo("'-nota");
        assertThat(DataExportZipFactory.text("@nome")).isEqualTo("'@nome");
        assertThat(DataExportZipFactory.text("\tx")).isEqualTo("'\tx");
        assertThat(DataExportZipFactory.text("Leitura")).isEqualTo("Leitura");
        assertThat(DataExportZipFactory.text(null)).isEmpty();
    }

    @Test
    void keepsSystemGeneratedValuesUnchanged() {
        assertThat(DataExportZipFactory.value(new BigDecimal("-1.500"))).isEqualTo("-1.500");
        assertThat(DataExportZipFactory.value(-3)).isEqualTo("-3");
        assertThat(DataExportZipFactory.value(OffsetDateTime.parse("2026-01-02T03:04:05-03:00")))
                .isEqualTo("2026-01-02T03:04:05-03:00");
        assertThat(DataExportZipFactory.value(Instant.parse("2026-01-02T03:04:05Z"))).isEqualTo("2026-01-02T03:04:05Z");
        assertThat(DataExportZipFactory.quote("-1.500")).isEqualTo("\"-1.500\"");
        assertThat(DataExportZipFactory.quote("a\"b")).isEqualTo("\"a\"\"b\"");
    }

    @Test
    void exportsDaysOfWeekAsDayNumbersStartingOnMonday() {
        assertThat(DataExportZipFactory.daysOfWeek(127)).isEqualTo("1,2,3,4,5,6,7");
        assertThat(DataExportZipFactory.daysOfWeek(0b0010101)).isEqualTo("1,3,5");
        assertThat(DataExportZipFactory.daysOfWeek(0b1000000)).isEqualTo("7");
        assertThat(DataExportZipFactory.daysOfWeek(0)).isEmpty();
    }
}
