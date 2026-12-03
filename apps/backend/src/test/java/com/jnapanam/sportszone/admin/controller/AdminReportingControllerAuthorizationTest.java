package com.jnapanam.sportszone.admin.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

class AdminReportingControllerAuthorizationTest {
    @Test
    void globalReportsAndAuditLogsAreRestrictedToAdministrators() {
        PreAuthorize authorization = AdminReportingController.class.getAnnotation(PreAuthorize.class);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN')", authorization.value());
        org.junit.jupiter.api.Assertions.assertFalse(Arrays.asList(authorization.value().split(","))
                .contains("'OPERATIONS')"));
    }
}
