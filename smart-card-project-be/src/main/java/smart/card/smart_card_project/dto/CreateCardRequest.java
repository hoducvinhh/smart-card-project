package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateCardRequest(
        @NotBlank(message = "Card UID is required")
        @Size(max = 64)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Card UID may only contain letters, digits, '-' or '_'")
        String cardUid,

        @NotBlank(message = "Initial PIN is required")
        String pin,

        @NotBlank(message = "Reader code is required")
        @Size(max = 50)
        String readerCode,

        @NotBlank(message = "Full name is required")
        @Size(max = 120)
        String fullName,

        @NotNull(message = "Date of birth is required")
        @Past(message = "Date of birth must be in the past")
        LocalDate dateOfBirth,

        @NotBlank(message = "Student ID is required")
        @Size(max = 50)
        String studentId,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 120)
        String email,

        String avatarBase64,
        String avatarContentType
) {
}
