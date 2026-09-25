package com.eventbook.EventHub.services;

import com.eventbook.EventHub.repositories.EventPhotoRepository;
import com.eventbook.EventHub.domain.entity.EventPhoto;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.impl.EventPhotoServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventPhotoServiceImplTest {
    @Mock EventPhotoRepository eventPhotoRepository;
    @Mock EventRepository eventRepository;
    @Mock UserRepository userRepository;
    @InjectMocks EventPhotoServiceImpl service;

    @Test
    void rejectsSvgUploadBeforeLookingUpEventOrWritingFile() {
        MockMultipartFile svg = new MockMultipartFile("file", "photo.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"
                        .getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class,
                () -> service.uploadPhoto(UUID.randomUUID(), UUID.randomUUID(), svg));
        verifyNoInteractions(eventRepository, userRepository, eventPhotoRepository);
    }

    @Test
    void rejectsSpoofedJpegContent() {
        MockMultipartFile fake = new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                "not a jpeg".getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class,
                () -> service.uploadPhoto(UUID.randomUUID(), UUID.randomUUID(), fake));
        verifyNoInteractions(eventRepository, userRepository, eventPhotoRepository);
    }

    @Test
    void refusesToServePreviouslyStoredSvgAsSameOriginImage() {
        UUID photoId = UUID.randomUUID();
        EventPhoto photo = new EventPhoto();
        photo.setFileType("image/svg+xml");
        when(eventPhotoRepository.findById(photoId)).thenReturn(Optional.of(photo));

        assertThrows(IllegalArgumentException.class,
                () -> service.getPhotoContentType(photoId));
    }
}
