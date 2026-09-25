package com.eventbook.EventHub.domain.DTOs;


import com.eventbook.EventHub.domain.entity.TicketValidationMethod;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TicketValidationRequestDto {

    @NotNull(message = "Ticket or QR code ID is required")
    private UUID id;
    @NotNull(message = "Validation method is required")
    private TicketValidationMethod method;

}
