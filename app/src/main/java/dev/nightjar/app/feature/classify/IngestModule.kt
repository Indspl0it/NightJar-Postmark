package dev.nightjar.app.feature.classify

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.nightjar.app.core.log.ALog
import dev.nightjar.app.data.db.DetectionDao
import dev.nightjar.app.data.db.MessageDao
import dev.nightjar.app.data.db.NightjarDatabase
import dev.nightjar.app.data.db.PduDao
import dev.nightjar.app.data.db.TraceStepDao
import dev.nightjar.app.data.reconcile.ReconcileIngest
import dev.nightjar.app.data.reconcile.RoomConcatGroupLookup
import dev.nightjar.app.data.repository.MessageStore
import dev.nightjar.app.domain.ingest.AlertSink
import dev.nightjar.app.domain.ingest.CounterSink
import dev.nightjar.app.domain.ingest.CoverageSink
import dev.nightjar.app.domain.ingest.DetectionSink
import dev.nightjar.app.domain.ingest.IngestProcessor
import dev.nightjar.app.domain.ingest.MessageSeveritySink
import dev.nightjar.app.domain.ingest.PipelineFactory
import dev.nightjar.app.domain.ingest.ProcessingPipeline
import dev.nightjar.app.domain.ingest.RuleMatchSink
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.contract.ClassId
import javax.inject.Singleton

/** Wiring for [IngestProcessor]. The domain package keeps no Hilt module. */
@Module
@InstallIn(SingletonComponent::class)
object IngestModule {
    @Provides
    @Singleton
    fun pipelineFactory(
        factory: ClassifierFactory,
        detections: DetectionSink,
        coverage: CoverageSink,
        counters: CounterSink,
        ruleMatches: RuleMatchSink,
        severities: MessageSeveritySink,
        alerts: AlertSink,
    ): PipelineFactory =
        PipelineFactory {
            ProcessingPipeline(
                classifier = factory.classifier(),
                detections = detections,
                coverage = coverage,
                counters = counters,
                ruleMatches = ruleMatches,
                severities = severities,
                alerts = alerts,
            )
        }

    /** The ingest step that corrects a "malformed SMS" class, with the message table as the store of open sets. */
    @Provides
    @Singleton
    fun reconcileIngest(
        titles: Explainer,
        messages: MessageDao,
        pdus: PduDao,
    ): ReconcileIngest = ReconcileIngest(titles, RoomConcatGroupLookup(messages, pdus))

    /**
     * The one-time repair of the rows that were stored before the ingest step existed.
     *
     * One collaborator per table and step of the repair.
     */
    @Suppress("LongParameterList")
    @Provides
    @Singleton
    fun malformedRowRepair(
        @ApplicationContext context: Context,
        db: NightjarDatabase,
        messages: MessageDao,
        pdus: PduDao,
        traces: TraceStepDao,
        detections: DetectionDao,
        store: MessageStore,
        reconcile: ReconcileIngest,
        counters: CounterSink,
        processor: IngestProcessor,
        severities: SeverityReclassifierService,
        log: ALog,
    ): MalformedRowRepair =
        MalformedRowRepair(
            db = db,
            messages = messages,
            pdus = pdus,
            traces = traces,
            detections = detections,
            store = store,
            reconcile = reconcile,
            counters = counters,
            progress = PrefsRepairProgress(context),
            postProcess = { ids -> processor.process(ids) },
            reclassifyMalformed = { severities.reclassify(listOf(ClassId.MALFORMED_SMS, ClassId.WAP_UNREADABLE)) },
            log = log,
        )
}
