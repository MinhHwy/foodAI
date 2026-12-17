import com.foodai.backend.BackendApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.net.URI;
import javax.sql.DataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.env.Environment;

/** Local-only launch guard; not part of application source or production builds. */
public final class LocalStagingLauncher {
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh";

    private static IllegalStateException stop(String message) {
        // Do not attach driver exceptions: connection errors may contain credentials.
        return new IllegalStateException("LOCAL STAGING GUARD: " + message);
    }

    private static void verify(Connection connection, String phase) {
        try {
            URI endpoint = URI.create(connection.getMetaData().getURL().substring("jdbc:".length()));
            if (!"127.0.0.1".equals(endpoint.getHost()) || endpoint.getPort() != 3306
                    || !"/foodai_staging".equals(endpoint.getPath())) {
                throw stop("Connection endpoint is not the permitted staging endpoint.");
            }
            connection.setReadOnly(true);
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT DATABASE(), @@port")) {
                if (!result.next() || !"foodai_staging".equals(result.getString(1)) || result.getInt(2) != 3306) {
                    throw stop("SELECT DATABASE()/port did not match staging.");
                }
            }
            System.out.println("LOCAL STAGING GUARD PASS [" + phase + "]: 127.0.0.1:3306/foodai_staging (SELECT only)");
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Exception failure) {
            throw stop("Read-only identity check failed; exception type=" + failure.getClass().getSimpleName());
        }
    }

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(BackendApplication.class);
        application.addInitializers(context -> {
            Environment environment = context.getEnvironment();
            if (!URL.equals(environment.getProperty("spring.datasource.url"))
                    || !"validate".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))
                    || !"never".equals(environment.getProperty("spring.sql.init.mode"))) {
                throw stop("Effective datasource/DDL/init configuration is unsafe.");
            }
            if (environment.getProperty("spring.datasource.jndi-name") != null) {
                throw stop("JNDI datasource overrides are not permitted by this local launcher.");
            }
            String hikariUrl = environment.getProperty("spring.datasource.hikari.jdbc-url");
            if (hikariUrl != null && !URL.equals(hikariUrl)) {
                throw stop("Conflicting spring.datasource.hikari.jdbc-url override; value not displayed.");
            }
            String username = environment.getProperty("spring.datasource.username");
            String password = environment.getProperty("spring.datasource.password");
            try (Connection connection = DriverManager.getConnection(URL, username, password)) {
                verify(connection, "resolved Spring configuration");
            } catch (IllegalStateException failure) {
                throw failure;
            } catch (Exception failure) {
                throw stop("Cannot verify staging connection; exception type=" + failure.getClass().getSimpleName());
            }
            context.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
                @Override public Object postProcessAfterInitialization(Object bean, String name) throws BeansException {
                    if (bean instanceof DataSource datasource) {
                        try (Connection connection = datasource.getConnection()) {
                            verify(connection, "actual DataSource");
                        } catch (Exception failure) {
                            throw new BeanCreationException(name, "LOCAL STAGING GUARD: actual DataSource identity check failed; details suppressed.");
                        }
                    }
                    return bean;
                }
            });
        });
        application.run(args);
    }
}
