package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record CardProfilePayload(
        @NotBlank(message = "Reader code is required")
        String readerCode,
        @NotBlank(message = "Full name is required")
        String fullName,
        @NotNull(message = "Date of birth is required")
        LocalDate dateOfBirth,
        @NotBlank(message = "Student ID is required")
        String studentId,
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        String email
) {
}
