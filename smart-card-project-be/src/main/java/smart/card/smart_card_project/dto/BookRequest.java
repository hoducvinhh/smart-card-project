package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import smart.card.smart_card_project.entity.BookStatus;

public record BookRequest(
        @NotBlank(message = "Book code is required")
        @Size(max = 50)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Book code may only contain letters, digits, '-' or '_'")
        String bookCode,

        @NotBlank(message = "Title is required")
        @Size(max = 200)
        String title,

        @NotBlank(message = "Author is required")
        @Size(max = 150)
        String author,

        @NotBlank(message = "Category is required")
        @Size(max = 100)
        String category,

        @Min(value = 0, message = "Total quantity must be >= 0")
        int totalQuantity,

        BookStatus status
) {
}
