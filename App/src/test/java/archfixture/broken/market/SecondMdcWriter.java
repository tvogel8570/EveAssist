package archfixture.broken.market;

import org.springframework.stereotype.Component;

/** Writes the log context itself, past the one class that lists what may go into it. */
@Component
public class SecondMdcWriter {

    public void label(String value) {
        org.slf4j.MDC.put("label", value);
    }
}
