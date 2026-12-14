package danhvu.example.identity_service.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;
import lombok.*;
import org.springframework.data.domain.Persistable;

import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
public class InvalidatedToken implements Persistable<String> {
    @Id
    private String id;
    private Date expiryTime;

    @Override
    @Transient
    public boolean isNew() {
        return true;
    }
}
