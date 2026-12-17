package cl.gobook.gobook_reading_service;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import cl.gobook.gobook_reading_service.controller.ReportController;
import cl.gobook.gobook_reading_service.kafka.ReadingEventsProducer;
import cl.gobook.gobook_reading_service.messaging.reports.ReportRequestListener;

/**
 * Sin el perfil "messaging" Reading Service funciona como en EP1: no se crea
 * ningún bean AMQP ni se exponen los endpoints de informes asíncronos.
 * (Usa la base de datos local, como GobookReadingServiceApplicationTests.)
 */
@SpringBootTest
class MessagingProfileIsolationTests {

    @Autowired
    private ApplicationContext context;

    @Test
    void noRabbitBeansWithoutMessagingProfile() {
        assertThat(context.getBeanNamesForType(ConnectionFactory.class)).isEmpty();
        assertThat(context.getBeanNamesForType(RabbitTemplate.class)).isEmpty();
        assertThat(context.getBeanNamesForType(ReportRequestListener.class)).isEmpty();
        assertThat(context.getBeanNamesForType(ReportController.class)).isEmpty();
    }

    /** EP5: sin el perfil "kafka" no hay productor ni declaración de tópicos (sin conexiones al clúster). */
    @Test
    void noKafkaProducerOrTopicsWithoutKafkaProfile() {
        assertThat(context.getBeanNamesForType(ReadingEventsProducer.class)).isEmpty();
        assertThat(context.getBeanNamesForType(NewTopic.class)).isEmpty();
    }
}
