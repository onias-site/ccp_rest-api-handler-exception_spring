package com.ccp.rest.api.spring.servlet.filters;

import java.io.IOException;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Answers right away, with 404 and an empty body, every request that no route of the API handles: the URL scans of the
 * bots ({@code /robots.txt}, {@code /public/.env}, {@code /wp-login.php}, {@code /.git/config} and whatever else they
 * try), known or not. The route is looked up in the same handler mappings the {@code DispatcherServlet} uses, so a new
 * endpoint needs no change here. Until 2026-12-02 such a request crossed the whole chain (the other filters, the
 * dispatcher, the {@code NoHandlerFoundException} and the exception handler) to end in a 404 whose body was {@code {}}.
 * <p>A path that some route has, under another method, goes on, so that Spring answers it 405; the error dispatch of the
 * servlet container ({@code /error}) is a route as well.
 */
public class CcpUnknownRouteFilter implements Filter {

	/**
	 * The handler mappings of the application context, the same the dispatcher detects, read on each request: the filters
	 * are registered before the dispatcher and its mappings exist.
	 */
	private final ObjectProvider<HandlerMapping> handlerMappings;

	/**
	 * Creates the filter.
	 * @param handlerMappings the handler mappings of the application context
	 */
	public CcpUnknownRouteFilter(ObjectProvider<HandlerMapping> handlerMappings) {
		this.handlerMappings = handlerMappings;
	}

	/**
	 * Lets a request with a route go on and answers the others with 404 and an empty body.
	 * @param req the request
	 * @param res the response
	 * @param chain the filter chain
	 * @throws IOException from the chain
	 * @throws ServletException from the chain
	 */
	public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain) throws IOException, ServletException {
		HttpServletRequest request = (HttpServletRequest) req;
		boolean knownRoute = this.hasARoute(request);

		if(knownRoute) {
			chain.doFilter(req, res);
			return;
		}

		HttpServletResponse response = (HttpServletResponse) res;
		int notFound = HttpStatus.NOT_FOUND.value();
		response.setStatus(notFound);
		response.setContentLength(0);
	}

	/**
	 * Whether some handler mapping handles the request. A mapping that refuses it with an error (another method, another
	 * media type) has the path, so the request has a route and Spring answers the error.
	 * @param request the request
	 * @return true when some route handles it
	 */
	private boolean hasARoute(HttpServletRequest request) {
		boolean alreadyParsed = ServletRequestPathUtils.hasParsedRequestPath(request);

		if(alreadyParsed) {
			return this.anyMappingHandles(request);
		}

		// the mappings by path pattern read the path parsed by the dispatcher, which has not run yet
		ServletRequestPathUtils.parseAndCache(request);
		boolean knownRoute = this.anyMappingHandles(request);
		// the dispatcher parses the path again, as if this lookup had never happened
		ServletRequestPathUtils.clearParsedRequestPath(request);
		return knownRoute;
	}

	/**
	 * Whether some handler mapping handles the request, its path already parsed.
	 * @param request the request
	 * @return true when some route handles it
	 */
	private boolean anyMappingHandles(HttpServletRequest request) {
		List<HandlerMapping> mappingsInOrder = this.handlerMappings.orderedStream().toList();
		for (HandlerMapping handlerMapping : mappingsInOrder) {
			boolean handled = handles(handlerMapping, request);
			if(handled) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether one handler mapping handles the request.
	 * @param handlerMapping the handler mapping
	 * @param request the request
	 * @return true when it gives a handler or refuses the request with an error
	 */
	private static boolean handles(HandlerMapping handlerMapping, HttpServletRequest request) {
		try {
			HandlerExecutionChain handler = handlerMapping.getHandler(request);
			boolean found = handler != null;
			return found;
		} catch (Exception e) {
			return true;
		}
	}
}
