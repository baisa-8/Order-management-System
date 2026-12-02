package com.wholesale.oms.io;

import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.io.StockCsvParser.ParsedStockCsv;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockCsvParserTest {

    private final StockCsvParser parser = new StockCsvParser();

    @ParameterizedTest
    @CsvSource({
            "'SKU-BEV-001,25,PO-101', SKU-BEV-001, 25, PO-101",
            "'  sku-pan-002 , 10 , \"PO, Batch 2\" ', SKU-PAN-002, 10, 'PO, Batch 2'",
            "'SKU_PKG_001,1,', SKU_PKG_001, 1, ''"
    })
    void parse_acceptsValidRowsAndNormalizesFields(String line, String expectedSku, int expectedQty, String expectedRef)
            throws IOException {
        String content = "sku,quantity,reference\n" + line + "\n";
        ParsedStockCsv result = parser.parse(new BufferedReader(new StringReader(content)));

        assertThat(result.rejections()).isEmpty();
        assertThat(result.validRows()).hasSize(1);
        assertThat(result.validRows().get(0).sku()).isEqualTo(expectedSku);
        assertThat(result.validRows().get(0).quantity()).isEqualTo(expectedQty);
        assertThat(result.validRows().get(0).reference()).isEqualTo(expectedRef);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SKU-BEV-001,0,PO-1",
            "SKU-BEV-001,-10,PO-2",
            "SKU-BEV-001,abc,PO-3",
            "SKU-BEV-001,,PO-4",
            "bad sku!,10,PO-5",
            "SKU-BEV-001,10",
            "SKU-BEV-001,10,PO-6,extra-col",
            "\"SKU-BEV-001,10,unclosed-quote",
            "SKU-BEV-001,99999999999999,PO-overflow"
    })
    void parse_rejectsMalformedLinesWithReason(String badLine) throws IOException {
        String content = "sku,quantity,reference\n" + badLine + "\n";
        ParsedStockCsv result = parser.parse(new BufferedReader(new StringReader(content)));

        assertThat(result.validRows()).isEmpty();
        assertThat(result.totalDataLines()).isEqualTo(1);
        assertThat(result.rejections()).hasSize(1);
        assertThat(result.rejections().get(0).lineNumber()).isEqualTo(2);
        assertThat(result.rejections().get(0).reason()).isNotBlank();
    }

    @Test
    void parse_skipsBlankLinesAndWorksWithoutHeader() throws IOException {
        String content = "\nSKU-A1,5,REF-1\n\nSKU-A2,7,REF-2\n";
        ParsedStockCsv result = parser.parse(new BufferedReader(new StringReader(content)));

        assertThat(result.totalDataLines()).isEqualTo(2);
        assertThat(result.validRows()).hasSize(2);
        assertThat(result.rejections()).isEmpty();
    }

    @Test
    void parse_throwsValidationExceptionWhenFileMissing() {
        assertThatThrownBy(() -> parser.parse(Path.of("does-not-exist-12345.csv")))
                .isInstanceOf(ValidationException.class);
    }
}
