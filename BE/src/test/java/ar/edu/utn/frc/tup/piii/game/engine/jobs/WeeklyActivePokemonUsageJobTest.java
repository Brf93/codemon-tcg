package ar.edu.utn.frc.tup.piii.game.engine.jobs;

import ar.edu.utn.frc.tup.piii.game.service.WeeklyActivePokemonUsageService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class WeeklyActivePokemonUsageJobTest {

    private final WeeklyActivePokemonUsageService service = mock(WeeklyActivePokemonUsageService.class);
    private final WeeklyActivePokemonUsageJob job = new WeeklyActivePokemonUsageJob(service);

    @Test
    void startup_calculatesTheClosedWeek() {
        job.onStartup();

        verify(service).rebuildPreviousClosedWeek();
    }

    @Test
    void aFailureDoesNotStopTheServer() {
        doThrow(new IllegalStateException("db")).when(service).rebuildPreviousClosedWeek();

        assertThatCode(job::onStartup).doesNotThrowAnyException();
    }
}
