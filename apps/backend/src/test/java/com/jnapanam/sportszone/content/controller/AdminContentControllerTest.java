package com.jnapanam.sportszone.content.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.content.dto.*;
import com.jnapanam.sportszone.content.model.InquiryStatus;
import com.jnapanam.sportszone.content.service.ContentService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

class AdminContentControllerTest {
    private ContentService service;
    private AdminContentController controller;

    @BeforeEach
    void setUp() {
        service = mock(ContentService.class);
        controller = new AdminContentController(service);
    }

    @Test
    void contentAdministrationIsRestrictedToStaffRoles() {
        PreAuthorize authorization = AdminContentController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(authorization);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN','OPERATIONS')", authorization.value());
    }

    @Test
    void delegatesEventQueriesAndMutations() {
        UUID id = UUID.randomUUID();

        controller.events();
        controller.createEvent(null);
        controller.updateEvent(id, null);
        controller.eventStatus(id, null);

        verify(service).allEvents();
        verify(service).createEvent(null);
        verify(service).updateEvent(id, null);
        verify(service).eventStatus(id, null);
        verifyNoMoreInteractions(service);
    }

    @Test
    void delegatesAnnouncementQueriesAndMutations() {
        UUID id = UUID.randomUUID();

        controller.announcements();
        controller.createAnnouncement(null);
        controller.announcementStatus(id, null);

        verify(service).allAnnouncements();
        verify(service).createAnnouncement(null);
        verify(service).announcementStatus(id, null);
        verifyNoMoreInteractions(service);
    }

    @Test
    void delegatesGalleryAndPageQueriesAndMutations() {
        controller.gallery();
        controller.createGallery(null);
        controller.pages();
        controller.savePage(null);

        verify(service).allGallery();
        verify(service).createGallery(null);
        verify(service).allPages();
        verify(service).savePage(null);
        verifyNoMoreInteractions(service);
    }

    @Test
    void delegatesInquiryListingWithOptionalStatusAndStatusUpdates() {
        UUID id = UUID.randomUUID();

        controller.inquiries(null);
        controller.inquiries(InquiryStatus.NEW);
        controller.inquiryStatus(id, null);

        verify(service).inquiries(null);
        verify(service).inquiries(InquiryStatus.NEW);
        verify(service).inquiryStatus(id, null);
        verifyNoMoreInteractions(service);
    }
}
