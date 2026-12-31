package com.menta.bff.infrastructure.web.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Form backing the administrator's QR reader registration page ({@code /gestion/dispositivos/nuevo}, #372).
 *
 * <p>The constraints mirror {@code RegisterPhysicalDeviceRequest} of the Physical API (name required and at most 120
 * characters, location required and at most 160) so the administrator gets Spanish field errors without a round trip.
 * The API stays authoritative. The expiry is optional: a day typed as {@code AAAA-MM-DD} (what a date input submits),
 * the last one the reader is accepted.
 * </p>
 */
@Getter
@Setter
@NoArgsConstructor
public class RegisterDeviceForm {

    @NotBlank(message = "Ingresá el nombre del lector")
    @Size(max = 120, message = "El nombre no puede superar los 120 caracteres")
    private String name;

    @NotBlank(message = "Ingresá la ubicación del lector")
    @Size(max = 160, message = "La ubicación no puede superar los 160 caracteres")
    private String location;

    private String expiresOn;

    /**
     * Checks that the expiry is empty or a real day in {@code AAAA-MM-DD} form.
     *
     * @return true when the expiry can be read
     */
    @AssertTrue(message = "Ingresá una fecha válida con el formato AAAA-MM-DD")
    public boolean isExpiresOnValid() {
        if (expiresOn == null || expiresOn.isEmpty()) {
            return true;
        }
        try {
            LocalDate.parse(expiresOn);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    /**
     * Returns the expiry as a day.
     *
     * @return the day, or {@code null} when none was given; only meaningful once the form validated
     */
    public LocalDate parsedExpiresOn() {
        return expiresOn == null || expiresOn.isEmpty() ? null : LocalDate.parse(expiresOn);
    }

    /**
     * Stores the name without surrounding whitespace.
     *
     * @param name the submitted name, possibly null
     */
    public void setName(String name) {
        this.name = name == null ? null : name.strip();
    }

    /**
     * Stores the location without surrounding whitespace.
     *
     * @param location the submitted location, possibly null
     */
    public void setLocation(String location) {
        this.location = location == null ? null : location.strip();
    }

    /**
     * Stores the expiry without surrounding whitespace.
     *
     * @param expiresOn the submitted day, possibly null
     */
    public void setExpiresOn(String expiresOn) {
        this.expiresOn = expiresOn == null ? null : expiresOn.strip();
    }
}
