package org.springframework.samples.petclinic.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.logs.GlobalLoggerProvider;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import io.opentelemetry.exporter.otlp.logs.OtlpGrpcLogRecordExporter;
import io.opentelemetry.exporter.otlp.metrics.OtlpGrpcMetricExporter;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.semconv.resource.attributes.ResourceAttributes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenTelemetryConfig {

	private static final String SERVICE_NAME = System.getenv().getOrDefault("OTEL_SERVICE_NAME", "spring-petclinic");

	@Bean
	public OpenTelemetry openTelemetry() {
		// Set resource attributes
		Resource resource = Resource.getDefault()
			.merge(Resource.create(Attributes.builder()
				.put(ResourceAttributes.SERVICE_NAME, SERVICE_NAME)
				.put(ResourceAttributes.SERVICE_VERSION, "1.0")
				.put(ResourceAttributes.DEPLOYMENT_ENVIRONMENT, "demo")
				.build()));

		// Configure logger provider
		var loggerProviderBuilder = SdkLoggerProvider.builder().setResource(resource);

		// Only add log processor if OTEL_LOGS_EXPORTER is not set to "none"
		String logsExporter = System.getenv().getOrDefault("OTEL_LOGS_EXPORTER", "otlp");
		if (!"none".equals(logsExporter)) {
			loggerProviderBuilder.addLogRecordProcessor(
					BatchLogRecordProcessor
						.builder(OtlpGrpcLogRecordExporter.builder()
							.setEndpoint(System.getenv()
								.getOrDefault("OTEL_EXPORTER_OTLP_ENDPOINT", "http://localhost:14317"))
							.build())
						.build());
		}

		SdkLoggerProvider sdkLoggerProvider = loggerProviderBuilder.build();

		// Configure tracer provider
		SdkTracerProvider sdkTracerProvider = SdkTracerProvider.builder()
			.setResource(resource)
			.setSampler(Sampler.alwaysOn())
			.addSpanProcessor(
					BatchSpanProcessor
						.builder(OtlpGrpcSpanExporter.builder()
							.setEndpoint(System.getenv()
								.getOrDefault("OTEL_EXPORTER_OTLP_ENDPOINT", "http://localhost:14317"))
							.build())
						.build())
			.build();

		// Configure meter provider
		SdkMeterProvider sdkMeterProvider = SdkMeterProvider.builder()
			.setResource(resource)
			.registerMetricReader(
					PeriodicMetricReader
						.builder(OtlpGrpcMetricExporter.builder()
							.setEndpoint(System.getenv()
								.getOrDefault("OTEL_EXPORTER_OTLP_ENDPOINT", "http://localhost:14317"))
							.build())
						.build())
			.build();

		// Create and register the OpenTelemetry SDK globally
		OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
			.setTracerProvider(sdkTracerProvider)
			.setLoggerProvider(sdkLoggerProvider)
			.setMeterProvider(sdkMeterProvider)
			.setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
			.buildAndRegisterGlobal();

		// Set logger provider as global instance
		GlobalLoggerProvider.set(sdk.getSdkLoggerProvider());

		// Add shutdown hook
		Runtime.getRuntime().addShutdownHook(new Thread(sdk::close));

		return sdk;
	}

}