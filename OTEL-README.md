# OpenTelemetry Integration in Spring PetClinic

This document describes the OpenTelemetry integration implemented in the Spring PetClinic application for distributed tracing, metrics collection, and logging.

## Table of Contents
- [Overview](#overview)
- [Dependencies](#dependencies)
- [Configuration](#configuration)
- [Implementation Details](#implementation-details)
- [Usage](#usage)
- [Monitoring](#monitoring)

## Overview

OpenTelemetry has been integrated into this application to provide:
- Distributed tracing across HTTP requests
- Custom span attributes for business operations
- Error tracking and exception handling
- Log correlation with traces
- Metrics collection and export
- Context propagation using W3C trace context

## Dependencies

The following OpenTelemetry dependencies have been added to `pom.xml`:

```xml
<!-- OpenTelemetry Core Dependencies -->
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-api</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-sdk</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-otlp</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-semconv</artifactId>
</dependency>

<!-- Logging Integration -->
<dependency>
    <groupId>io.opentelemetry.instrumentation</groupId>
    <artifactId>opentelemetry-logback-appender-1.0</artifactId>
    <version>1.25.1-alpha</version>
</dependency>
```

## Configuration

### 1. OpenTelemetry Configuration (`OpenTelemetryConfig.java`)

```java
@Configuration
public class OpenTelemetryConfig {
    @Bean
    public OpenTelemetry openTelemetry() {
        Resource resource = Resource.getDefault()
            .merge(Resource.create(Attributes.builder()
                .put(ResourceAttributes.SERVICE_NAME, SERVICE_NAME)
                .put(ResourceAttributes.SERVICE_VERSION, "1.0")
                .put(ResourceAttributes.DEPLOYMENT_ENVIRONMENT, "demo")
                .build()));

        // Configure tracer provider
        SdkTracerProvider sdkTracerProvider = SdkTracerProvider.builder()
            .setResource(resource)
            .setSampler(Sampler.alwaysOn())
            .addSpanProcessor(BatchSpanProcessor...)
            .build();

        // Configure metrics and logging
        // ...
    }
}
```

### 2. Environment Properties (`application-otel.properties`)

```properties
otel.service.name=spring-petclinic
otel.exporter.otlp.endpoint=${OTEL_EXPORTER_OTLP_ENDPOINT:http://localhost:4317}
otel.traces.exporter=otlp
otel.metrics.exporter=otlp
otel.logs.exporter=otlp
```

### 3. Logback Configuration (`logback-spring.xml`)

```xml
<configuration>
    <appender name="otel-otlp" 
              class="io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender">
        <captureExperimentalAttributes>false</captureExperimentalAttributes>
        <captureCodeAttributes>true</captureCodeAttributes>
        <captureKeyValuePairAttributes>true</captureKeyValuePairAttributes>
    </appender>
    <!-- ... other configuration -->
</configuration>
```

## Implementation Details

### 1. Tracing Filter

The `TracingFilter` class implements request tracing:

```java
@Component
public class TracingFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, 
                                  HttpServletResponse response,
                                  FilterChain filterChain) {
        Span span = tracer.spanBuilder(request.getRequestURI())
            .setSpanKind(SpanKind.SERVER)
            .setParent(extractedContext)
            .startSpan();
        
        try (Scope scope = span.makeCurrent()) {
            span.setAttribute("http.method", request.getMethod());
            // Add request attributes
            filterChain.doFilter(request, response);
            // Add response attributes
        } catch (Exception e) {
            span.setStatus(StatusCode.ERROR, e.getMessage());
            span.recordException(e);
            throw e;
        } finally {
            span.end();
        }
    }
}
```

### 2. Controller Instrumentation

Controllers are instrumented to create spans for business operations:

```java
@Controller
class OwnerController {
    private final Tracer tracer;
    
    public OwnerController(OwnerRepository owners, OpenTelemetry openTelemetry) {
        this.tracer = openTelemetry.getTracer(
            "org.springframework.samples.petclinic.owner.OwnerController"
        );
    }
}
```

## Usage

### Environment Variables

Set the following environment variables before starting the application:

```bash
OTEL_SERVICE_NAME="spring-petclinic"
OTEL_EXPORTER_OTLP_ENDPOINT="http://localhost:4317"
OTEL_EXPORTER_OTLP_PROTOCOL="grpc"
OTEL_LOGS_EXPORTER="none"
OTEL_METRICS_EXPORTER="none"
```

### Starting the Application

In PowerShell:
```powershell
$env:OTEL_SERVICE_NAME = "spring-petclinic"
$env:OTEL_EXPORTER_OTLP_ENDPOINT = "http://localhost:4317"
$env:OTEL_EXPORTER_OTLP_PROTOCOL = "grpc"
$env:OTEL_LOGS_EXPORTER = "none"
$env:OTEL_METRICS_EXPORTER = "none"
./mvnw clean spring-boot:run
```

## Monitoring

### Jaeger UI

Access the Jaeger UI at `http://localhost:16686` to view:
- Distributed traces
- Service dependencies
- Trace timeline
- Span details and tags
- Error information

### Features Available

1. **Request Tracing**
   - HTTP request/response details
   - Method execution timing
   - Error tracking
   - Context propagation

2. **Business Operation Tracing**
   - Owner operations
   - Pet management
   - Visit scheduling
   - Database operations

3. **Metrics**
   - Request counts
   - Response times
   - Error rates
   - Custom business metrics

4. **Logging**
   - Correlated logs with traces
   - Structured logging
   - Error logging with stack traces

### Best Practices Implemented

1. **Span Management**
   - Proper span creation and closing
   - Error handling and status setting
   - Appropriate attribute tagging
   - Context propagation

2. **Resource Attribution**
   - Service identification
   - Version tracking
   - Environment labeling
   - Deployment information

3. **Performance Considerations**
   - Batch processing of spans
   - Sampling configuration
   - Resource cleanup
   - Shutdown handling

4. **Security**
   - No sensitive data in spans
   - Configurable endpoint security
   - Environment-based configuration

## Additional Information

For more details about OpenTelemetry:
- [OpenTelemetry Documentation](https://opentelemetry.io/docs/)
- [Spring Boot Integration](https://docs.spring.io/spring-boot/docs/current/reference/html/actuator.html#actuator.metrics)