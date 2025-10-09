/*
 * Copyright 2012-2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.owner;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import jakarta.validation.Valid;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.MeterProvider;

/**
 * @author Juergen Hoeller
 * @author Ken Krebs
 * @author Arjen Poutsma
 * @author Wick Dynex
 */
@Controller
@RequestMapping("/owners/{ownerId}")
class PetController {

	private static final String VIEWS_PETS_CREATE_OR_UPDATE_FORM = "pets/createOrUpdatePetForm";

	private final OwnerRepository owners;

	private final PetTypeRepository types;

	private final Tracer tracer;

	private final Meter meter;

	public PetController(OwnerRepository owners, PetTypeRepository types, OpenTelemetry openTelemetry) {
		this.owners = owners;
		this.types = types;
		this.tracer = openTelemetry.getTracer("org.springframework.samples.petclinic.owner.PetController");
		this.meter = openTelemetry.getMeterProvider().get("org.springframework.samples.petclinic.owner.PetController");

	}

	@ModelAttribute("types")
	public Collection<PetType> populatePetTypes() {
		return this.types.findPetTypes();
	}

	@ModelAttribute("owner")
	public Owner findOwner(@PathVariable("ownerId") int ownerId) {
		Span span = tracer.spanBuilder("findOwner").startSpan();
		try (Scope scope = span.makeCurrent()) {
			span.setAttribute("owner.id", ownerId);
			Optional<Owner> optionalOwner = this.owners.findById(ownerId);
			Owner owner = optionalOwner.orElseThrow(() -> {
				span.setStatus(StatusCode.ERROR, "Owner not found");
				return new IllegalArgumentException("Owner not found with id: " + ownerId);
			});
			span.setAttribute("owner.name", owner.getFirstName() + " " + owner.getLastName());
			return owner;
		}
		finally {
			span.end();
		}
	}

	@ModelAttribute("pet")
	public Pet findPet(@PathVariable("ownerId") int ownerId,
			@PathVariable(name = "petId", required = false) Integer petId) {

		if (petId == null) {
			return new Pet();
		}

		Optional<Owner> optionalOwner = this.owners.findById(ownerId);
		Owner owner = optionalOwner.orElseThrow(() -> new IllegalArgumentException(
				"Owner not found with id: " + ownerId + ". Please ensure the ID is correct "));
		return owner.getPet(petId);
	}

	@InitBinder("owner")
	public void initOwnerBinder(WebDataBinder dataBinder) {
		dataBinder.setDisallowedFields("id");
	}

	@InitBinder("pet")
	public void initPetBinder(WebDataBinder dataBinder) {
		dataBinder.setValidator(new PetValidator());
	}

	@GetMapping("/pets/new")
	public String initCreationForm(Owner owner, ModelMap model) {
		Pet pet = new Pet();
		owner.addPet(pet);
		return VIEWS_PETS_CREATE_OR_UPDATE_FORM;
	}

	@PostMapping("/pets/new")
	public String processCreationForm(Owner owner, @Valid Pet pet, BindingResult result,
			RedirectAttributes redirectAttributes) {

		Span span = tracer.spanBuilder("createPet").startSpan();
		LongCounter PetCreated = meter.counterBuilder("Pet_created_total")
			.setDescription("Number of Pet records created")
			.setUnit("1")
			.build();
		try (Scope scope = span.makeCurrent()) {
			// Add owner context to span
			span.setAttribute("owner.id", owner.getId());
			span.setAttribute("owner.name", owner.getFirstName() + " " + owner.getLastName());

			// Add pet details to span
			span.setAttribute("pet.name", pet.getName());
			if (pet.getType() != null) {
				span.setAttribute("pet.type", pet.getType().getName());
			}
			if (pet.getBirthDate() != null) {
				span.setAttribute("pet.birthDate", pet.getBirthDate().toString());
			}

			// Validate duplicate pet name
			if (StringUtils.hasText(pet.getName()) && pet.isNew() && owner.getPet(pet.getName(), true) != null) {
				span.setStatus(StatusCode.ERROR, "Duplicate pet name");
				result.rejectValue("name", "duplicate", "already exists");
			}

			// Validate birth date
			LocalDate currentDate = LocalDate.now();
			if (pet.getBirthDate() != null && pet.getBirthDate().isAfter(currentDate)) {
				span.setStatus(StatusCode.ERROR, "Invalid birth date");
				result.rejectValue("birthDate", "typeMismatch.birthDate");
			}

			if (result.hasErrors()) {
				span.setStatus(StatusCode.ERROR, "Validation errors: " + result.getAllErrors());
				return VIEWS_PETS_CREATE_OR_UPDATE_FORM;
			}

			owner.addPet(pet);
			this.owners.save(owner);

			// At this point the pet should have an ID
			Integer petId = pet.getId();
			if (petId != null) {
				span.setAttribute("pet.id", petId);
			}
			span.setAttribute("pet.status", "created");

			redirectAttributes.addFlashAttribute("message", "New Pet has been Added");
			PetCreated.add(1);
			return "redirect:/owners/{ownerId}";
		}
		finally {
			span.end();
		}
	}

	@GetMapping("/pets/{petId}/edit")
	public String initUpdateForm() {
		return VIEWS_PETS_CREATE_OR_UPDATE_FORM;
	}

	@PostMapping("/pets/{petId}/edit")
	public String processUpdateForm(Owner owner, @Valid Pet pet, BindingResult result,
			RedirectAttributes redirectAttributes) {

		Span span = tracer.spanBuilder("updatePet").startSpan();
		try (Scope scope = span.makeCurrent()) {
			// Add context information to span
			span.setAttribute("pet.id", pet.getId());
			span.setAttribute("pet.name", pet.getName());
			span.setAttribute("owner.id", owner.getId());
			span.setAttribute("owner.name", owner.getFirstName() + " " + owner.getLastName());

			if (pet.getType() != null) {
				span.setAttribute("pet.type", pet.getType().getName());
			}
			if (pet.getBirthDate() != null) {
				span.setAttribute("pet.birthDate", pet.getBirthDate().toString());
			}

			String petName = pet.getName();

			// checking if the pet name already exists for the owner
			if (StringUtils.hasText(petName)) {
				Pet existingPet = owner.getPet(petName, false);
				if (existingPet != null && !existingPet.getId().equals(pet.getId())) {
					span.setStatus(StatusCode.ERROR, "Duplicate pet name");
					result.rejectValue("name", "duplicate", "already exists");
				}
			}

			LocalDate currentDate = LocalDate.now();
			if (pet.getBirthDate() != null && pet.getBirthDate().isAfter(currentDate)) {
				span.setStatus(StatusCode.ERROR, "Invalid birth date");
				result.rejectValue("birthDate", "typeMismatch.birthDate");
			}

			if (result.hasErrors()) {
				span.setStatus(StatusCode.ERROR, "Validation errors: " + result.getAllErrors());
				return VIEWS_PETS_CREATE_OR_UPDATE_FORM;
			}

			updatePetDetails(owner, pet);

			// Record success in span
			span.setAttribute("pet.status", "updated");

			redirectAttributes.addFlashAttribute("message", "Pet details has been edited");
			return "redirect:/owners/{ownerId}";
		}
		finally {
			span.end();
		}
	}

	/**
	 * Updates the pet details if it exists or adds a new pet to the owner.
	 * @param owner The owner of the pet
	 * @param pet The pet with updated details
	 */
	private void updatePetDetails(Owner owner, Pet pet) {
		Pet existingPet = owner.getPet(pet.getId());
		if (existingPet != null) {
			// Update existing pet's properties
			existingPet.setName(pet.getName());
			existingPet.setBirthDate(pet.getBirthDate());
			existingPet.setType(pet.getType());
		}
		else {
			owner.addPet(pet);
		}
		this.owners.save(owner);
	}

}
