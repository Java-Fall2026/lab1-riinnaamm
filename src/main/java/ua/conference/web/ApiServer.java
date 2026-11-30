package ua.conference.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import ua.conference.repository.EventRepository;
import ua.conference.repository.VenueRepository;
import ua.conference.storage.ObjectMapperFactory;

import java.util.EnumSet;

public class ApiServer {
    private final Server server;
    private final ServerConnector connector;
    private final ValidatorFactory validatorFactory;

    public ApiServer(int port, VenueRepository venues, EventRepository events) {
        if (venues == null || events == null) {
            throw new IllegalArgumentException("Repositories cannot be null");
        }

        this.server = new Server();
        this.connector = new ServerConnector(server);
        this.connector.setPort(port);
        this.server.addConnector(connector);

        ObjectMapper mapper = ObjectMapperFactory.createJsonMapper();
        this.validatorFactory = Validation.buildDefaultValidatorFactory();
        Validator validator = validatorFactory.getValidator();
        JsonSupport jsonSupport = new JsonSupport(mapper, validator);

        ServletContextHandler context = new ServletContextHandler(ServletContextHandler.NO_SESSIONS);
        context.setContextPath("/");

        context.addFilter(new FilterHolder(new LoggingFilter()), "/*", EnumSet.of(DispatcherType.REQUEST));
        context.addFilter(new FilterHolder(new ErrorHandlingFilter(jsonSupport)), "/*", EnumSet.of(DispatcherType.REQUEST));

        context.addServlet(new ServletHolder(new VenueServlet(venues, jsonSupport)), "/api/venues/*");
        context.addServlet(new ServletHolder(new EventServlet(events, jsonSupport)), "/api/events/*");

        context.addServlet(new ServletHolder(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) {
                throw ApiException.notFound(
                        "Route not found: " + req.getRequestURI(),
                        "Маршрут не знайдено"
                );
            }
        }), "/");

        this.server.setHandler(context);
    }

    public void start() throws Exception {
        server.start();
    }

    public void stop() throws Exception {
        try {
            server.stop();
        } finally {
            validatorFactory.close();
        }
    }

    public int port() {
        return connector.getLocalPort();
    }
}