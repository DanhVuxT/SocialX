package danhvu.example.identity_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import danhvu.example.identity_service.entity.Permission;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RoleRequest {
    @NotBlank(message = "INVALID_INPUT")
    @Pattern(regexp = "[A-Z][A-Z0-9_]{1,49}", message = "INVALID_INPUT")
    String name;
    @Builder.Default
    Set<String> permissions = new java.util.HashSet<>();
}
