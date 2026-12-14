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
            hubRepository.save(new ReliefHub("Noida Sector 62 Relief Hub", "Delhi", "oxygen_cylinders", 18, 4.2, "demo only"));
            hubRepository.save(new ReliefHub("South Delhi reserve", "Delhi", "oxygen_cylinders", 3, 2.1, "demo only"));
            hubRepository.save(new ReliefHub("Ghaziabad Medical Depot", "Delhi", "oxygen_cylinders", 12, 8.5, "demo only"));
            hubRepository.save(new ReliefHub("Central cold store", "Delhi", "insulin_vials", 40, 5.4, "demo only"));
        }

        if (sopRepository.count() == 0) {
            sopRepository.save(new SopDocument(
                "sop-default-01",
                "Supply drill handbook v1",
                "CLINICAL_SOP",
                "Training exercise only. The sample drill labels a respiratory case with SpO2 below 90 percent as CRITICAL and records a request for oxygen_cylinders. The reviewer checks stock before marking the simulated dispatch. In the diabetes drill the insulin_vials request has HIGH priority. The pediatric drill files acute watery diarrhea in children under dehydration and uses the HIGH priority sample request for oral_rehydration_salts.",
                2,
                "READY"
            ));
        }
    }
}
