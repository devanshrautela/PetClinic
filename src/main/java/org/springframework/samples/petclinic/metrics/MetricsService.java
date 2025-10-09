package org.springframework.samples.petclinic.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class MetricsService {

	private final Counter ownersCreated;

	private final Counter petsRegistered;

	private final Counter visitsScheduled;

	public MetricsService(MeterRegistry registry) {
		this.ownersCreated = Counter.builder("owners_created_total")
			.description("Number of owner records created")
			.register(registry);

		this.petsRegistered = Counter.builder("pets_registered_total")
			.description("Number of pets registered")
			.register(registry);

		this.visitsScheduled = Counter.builder("visits_scheduled_total")
			.description("Number of visits scheduled")
			.register(registry);
	}

	public void incrementOwnerCreated() {
		this.ownersCreated.increment();
	}

	public void incrementPetRegistered() {
		this.petsRegistered.increment();
	}

	public void incrementVisitScheduled() {
		this.visitsScheduled.increment();
	}

}
