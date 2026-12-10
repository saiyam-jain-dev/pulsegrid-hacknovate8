package com.teambaki.pulsegrid.config;

import com.teambaki.pulsegrid.entity.ReliefHub;
import com.teambaki.pulsegrid.entity.Role;
import com.teambaki.pulsegrid.entity.SopDocument;
import com.teambaki.pulsegrid.entity.User;
import com.teambaki.pulsegrid.repository.ReliefHubRepository;
import com.teambaki.pulsegrid.repository.SopDocumentRepository;
import com.teambaki.pulsegrid.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final ReliefHubRepository hubRepository;
    private final SopDocumentRepository sopRepository;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(
        UserRepository userRepository,
        ReliefHubRepository hubRepository,
        SopDocumentRepository sopRepository,
        PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.hubRepository = hubRepository;
        this.sopRepository = sopRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() == 0) {
            String pass = passwordEncoder.encode("Pulse@123");
            userRepository.save(new User("Field Responder", "responder@pulsegrid.org", pass, Role.RESPONDER));
            userRepository.save(new User("Clinic Reviewer", "reviewer@pulsegrid.org", pass, Role.REVIEWER));
            userRepository.save(new User("Hub Admin", "admin@pulsegrid.org", pass, Role.ADMIN));
        }

        if (hubRepository.count() == 0) {
            hubRepository.save(new ReliefHub("Noida Sector 62 Relief Hub", "Delhi", "oxygen_cylinders", 18, 4.2, "+91-9811001101"));
            hubRepository.save(new ReliefHub("AIIMS Trauma Reserve", "Delhi", "oxygen_cylinders", 3, 2.1, "+91-9811001102"));
            hubRepository.save(new ReliefHub("Ghaziabad Medical Depot", "Delhi", "oxygen_cylinders", 12, 8.5, "+91-9811001103"));
            hubRepository.save(new ReliefHub("Safdarjung Cold Chain", "Delhi", "insulin_vials", 40, 5.4, "+91-9811001104"));
        }

        if (sopRepository.count() == 0) {
            sopRepository.save(new SopDocument(
                "sop-default-01",
                "Emergency Clinical Triage SOP v1",
                "CLINICAL_SOP",
                "Respiratory Emergency Triage SOP: If patient SpO2 falls below 90 percent or severe breathlessness is observed, classify severity as CRITICAL and administer supplemental oxygen immediately using oxygen_cylinders. Diabetic Emergency SOP: For conscious diabetic patients with high blood glucose or ketoacidosis symptoms, mark severity as HIGH and dispatch insulin_vials.",
                2,
                "READY"
            ));
        }
    }
}
