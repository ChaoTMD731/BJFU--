package com.bjfu.lincao.rpt;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.rpt.mapper.ReportContentMapper;
import com.bjfu.lincao.rpt.service.ReportContentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportContentServiceTest {
    @TempDir Path directory;
    private final ReportContentMapper mapper = mock(ReportContentMapper.class);
    private ReportContentService service;

    @BeforeEach void setup() {
        UserContext.set(new CurrentUser("10", 1, "/1/", List.of("DATA_ADMIN")));
        service = new ReportContentService(mapper, new ObjectMapper(), directory.toString());
    }

    @AfterEach void clear() { UserContext.clear(); }

    private void header(boolean readable, String status) {
        var start = LocalDateTime.of(2024, 1, 1, 0, 0);
        when(mapper.header(12L, "10")).thenReturn(new ReportContentMapper.Header(
            "ENV_DAILY", status, "/1/", start, start.plusDays(1), "data/reports/daily.csv", readable));
    }

    @Test void authorizedReaderGetsOriginalArchiveEvenWhenBusinessDataChanges() throws Exception {
        String csv = "片区,均温\n东沟,-6.3\n";
        Files.writeString(directory.resolve("daily.csv"), csv);
        header(true, "GENERATED");
        var result = service.read(12, 1, 20);
        assertEquals("ARCHIVE", result.source());
        assertEquals(csv, result.csv());
        verify(mapper, never()).environment(any(), anyLong(), anyInt());
    }

    @Test void archiveOnDiskDoesNotOverrideAccessOrReportStatus() throws Exception {
        Files.writeString(directory.resolve("daily.csv"), "private");
        header(false, "GENERATED");
        assertEquals(403, assertThrows(BusinessException.class, () -> service.read(12, 1, 20)).status.value());
        header(true, "EXPIRED");
        assertEquals(409, assertThrows(BusinessException.class, () -> service.read(12, 1, 20)).status.value());
    }
}
