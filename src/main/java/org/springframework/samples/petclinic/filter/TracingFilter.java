package org.springframework.samples.petclinic.filter;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.api.trace.StatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import org.springframework.lang.NonNull;
import java.util.List;

@Component
public class TracingFilter extends OncePerRequestFilter {

	private static final String SERVICE_NAME = System.getenv().getOrDefault("OTEL_SERVICE_NAME", "spring-petclinic");

	private static final TextMapGetter<HttpServletRequest> getter = new TextMapGetter<>() {
		@Override
		public Iterable<String> keys(HttpServletRequest carrier) {
			return Collections.list(carrier.getHeaderNames());
		}

		@Override
		public String get(HttpServletRequest carrier, String key) {
			return carrier.getHeader(key);
		}
	};

	@Override
	protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
			@NonNull FilterChain filterChain) throws ServletException, IOException {

		Tracer tracer = GlobalOpenTelemetry.getTracer(SERVICE_NAME);

		Context extractedContext = GlobalOpenTelemetry.getPropagators()
			.getTextMapPropagator()
			.extract(Context.current(), request, getter);

		Span span = tracer.spanBuilder(request.getRequestURI())
			.setSpanKind(SpanKind.SERVER)
			.setParent(extractedContext)
			.startSpan();

		try (Scope scope = span.makeCurrent()) {
			// Add common request attributes to the span
			span.setAttribute("http.method", request.getMethod());
			span.setAttribute("http.url", request.getRequestURL().toString());
			span.setAttribute("http.target", request.getRequestURI());
			span.setAttribute("http.host", request.getServerName());
			span.setAttribute("http.scheme", request.getScheme());
			span.setAttribute("http.user_agent", request.getHeader("User-Agent"));

			filterChain.doFilter(request, response);

			// Add response attributes
			span.setAttribute("http.status_code", response.getStatus());
			if (response.getStatus() >= 400) {
				span.setStatus(StatusCode.ERROR);
			}
		}
		catch (Exception e) {
			span.setStatus(StatusCode.ERROR, e.getMessage());
			span.recordException(e);
			throw e;
		}
		finally {
			span.end();
		}
	}

}