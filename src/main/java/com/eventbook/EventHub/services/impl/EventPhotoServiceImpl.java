package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.EventPhotoResponseDto;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventPhoto;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.exceptions.EventNotFoundException;
import com.eventbook.EventHub.exceptions.UserNotFoundException;
import com.eventbook.EventHub.repositories.EventPhotoRepository;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.EventPhotoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventPhotoServiceImpl implements EventPhotoService {

    private static final int MAX_PHOTOS_PER_USER_PER_EVENT = 5;
    private static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;
    private static final String UPLOAD_DIR = "uploads/photos/";

    private final EventPhotoRepository eventPhotoRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public EventPhotoResponseDto uploadPhoto(UUID eventId, UUID userId, MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        if (file.getSize() > MAX_PHOTO_BYTES) {
            throw new IllegalArgumentException("Photo must be 10 MB or smaller");
        }

        String contentType = file.getContentType();
        String fileExtension;
        try {
            fileExtension = verifiedImageExtension(file, contentType);
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not inspect uploaded photo", e);
        }

        Event event = eventRepository.findById(eventId).orElseThrow(() ->
                new EventNotFoundException(String.format("Event with id %s not found", eventId))
        );

        User user = userRepository.findById(userId).orElseThrow(() ->
                new UserNotFoundException(String.format("User with id %s not found", userId))
        );

        // Enforce max 5 photos per user per event limit!
        int userPhotoCount = eventPhotoRepository.countByEventIdAndUploaderId(eventId, userId);
        if (userPhotoCount >= MAX_PHOTOS_PER_USER_PER_EVENT) {
            throw new IllegalStateException("Maximum limit of " + MAX_PHOTOS_PER_USER_PER_EVENT + " photos per user reached for this event.");
        }

        try {
            // Ensure directory exists
            Path eventDir = Paths.get(UPLOAD_DIR, eventId.toString());
            Files.createDirectories(eventDir);

            String originalFilename = file.getOriginalFilename();
            String newFileName = UUID.randomUUID() + fileExtension;
            Path filePath = eventDir.resolve(newFileName);
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, filePath);
            }

            EventPhoto photo = EventPhoto.builder()
                    .event(event)
                    .uploader(user)
                    .fileName(originalFilename != null ? originalFilename : newFileName)
                    .fileType(contentType)
                    .storagePath(filePath.toString())
                    .build();

            EventPhoto savedPhoto = eventPhotoRepository.save(photo);

            log.info("User {} uploaded photo {} for event {} (Count: {}/5)",
                    user.getEmail(), savedPhoto.getId(), event.getName(), userPhotoCount + 1);

            return mapToDto(savedPhoto);

        } catch (IOException e) {
            log.error("Failed to save uploaded photo to disk: {}", e.getMessage());
            throw new RuntimeException("Could not store photo: " + e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventPhotoResponseDto> getPhotosForEvent(UUID eventId) {
        return eventPhotoRepository.findByEventIdOrderByUploadedAtDesc(eventId)
                .stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Resource getPhotoResource(UUID photoId) {
        EventPhoto photo = eventPhotoRepository.findById(photoId).orElseThrow(() ->
                new IllegalArgumentException("Photo not found with id: " + photoId)
        );
        Resource resource = new FileSystemResource(photo.getStoragePath());
        if (!resource.isReadable()) {
            throw new IllegalArgumentException("Photo file is unavailable: " + photoId);
        }
        return resource;
    }

    @Override
    @Transactional(readOnly = true)
    public String getPhotoContentType(UUID photoId) {
        EventPhoto photo = eventPhotoRepository.findById(photoId).orElseThrow(() ->
                new IllegalArgumentException("Photo not found with id: " + photoId)
        );
        String contentType = photo.getFileType();
        if (!"image/jpeg".equals(contentType)
                && !"image/png".equals(contentType)
                && !"image/webp".equals(contentType)) {
            throw new IllegalArgumentException("Unsupported stored photo type");
        }
        return contentType;
    }

    private String verifiedImageExtension(MultipartFile file, String contentType) throws IOException {
        byte[] header;
        try (InputStream input = file.getInputStream()) {
            header = input.readNBytes(12);
        }
        if ("image/jpeg".equals(contentType)
                && header.length >= 3
                && (header[0] & 0xff) == 0xff
                && (header[1] & 0xff) == 0xd8
                && (header[2] & 0xff) == 0xff) {
            return ".jpg";
        }
        if ("image/png".equals(contentType)
                && header.length >= 8
                && (header[0] & 0xff) == 0x89
                && header[1] == 'P' && header[2] == 'N' && header[3] == 'G'
                && (header[4] & 0xff) == 0x0d && (header[5] & 0xff) == 0x0a
                && (header[6] & 0xff) == 0x1a && (header[7] & 0xff) == 0x0a) {
            return ".png";
        }
        if ("image/webp".equals(contentType)
                && header.length >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return ".webp";
        }
        throw new IllegalArgumentException("Only JPEG, PNG, or WEBP photos are allowed");
    }

    private EventPhotoResponseDto mapToDto(EventPhoto photo) {
        return EventPhotoResponseDto.builder()
                .photoId(photo.getId())
                .eventId(photo.getEvent().getId())
                .uploaderName(photo.getUploader().getName())
                .fileName(photo.getFileName())
                .photoUrl("/api/v1/events/photos/" + photo.getId())
                .uploadedAt(photo.getUploadedAt())
                .build();
    }
}
