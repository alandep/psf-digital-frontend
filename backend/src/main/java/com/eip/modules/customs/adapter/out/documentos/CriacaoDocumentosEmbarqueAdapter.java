package com.eip.modules.customs.adapter.out.documentos;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.customs.api.CriacaoDocumentosEmbarquePort;
import com.eip.modules.customs.application.BlService;
import com.eip.modules.customs.application.BlViews.BillOfLadingView;
import com.eip.modules.customs.application.BlViews.BlCommand;
import com.eip.modules.customs.application.DueService;
import com.eip.modules.customs.application.DueViews.DueCommand;
import com.eip.modules.customs.application.DueViews.DueView;
import com.eip.modules.customs.application.InvService;
import com.eip.modules.customs.application.InvViews.InvoiceCommand;
import com.eip.modules.customs.application.InvViews.InvoiceView;
import com.eip.modules.customs.application.PackService;
import com.eip.modules.customs.application.PackViews.PackingListView;

import lombok.RequiredArgsConstructor;

/**
 * Cria rascunhos de DU-E, Invoice, Packing List e BL para um embarque delegando aos casos de uso
 * reais do Customs ({@link DueService}, {@link InvService}, {@link PackService}, {@link BlService}).
 * Todo documento nasce no estado inicial (rascunho); nenhum envio a orgao regulador e feito aqui.
 * Executa na transacao do chamador (cada servico usa {@code inTenant}, que junta a transacao).
 */
@Component
@RequiredArgsConstructor
class CriacaoDocumentosEmbarqueAdapter implements CriacaoDocumentosEmbarquePort {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final DueService due;
    private final InvService invoice;
    private final PackService packingList;
    private final BlService billOfLading;

    @Override
    public DocumentoCriado criarDue(UUID org, UUID userId, DadosEmbarque d) {
        DueCommand base = new DueCommand(d.exportador(), null, d.importador(), null, d.portoOrigem(),
                d.portoDestino(), d.incoterm(), d.modal(), null, null, null, null, null);
        if (d.exportId() == null) {
            return doDue(due.create(org, userId, null, base));
        }
        // Parte da exportacao (itens e dados comerciais) e sobrepoe os dados do embarque quando existem.
        DueView criada = due.createFromExport(org, userId, null, d.exportId());
        DueCommand merge = new DueCommand(
                first(d.exportador(), criada.exporterName()), criada.exporterCnpj(),
                first(d.importador(), criada.importerName()), criada.destinationCountry(),
                first(d.portoOrigem(), criada.portOrigin()), first(d.portoDestino(), criada.portDestination()),
                first(d.incoterm(), criada.incoterm()), first(d.modal(), criada.transportMode()),
                criada.contractNumber(), criada.invoiceNumber(), criada.currency(), criada.totalValue(),
                criada.version());
        return doDue(due.update(org, userId, null, UUID.fromString(criada.id()), merge));
    }

    @Override
    public DocumentoCriado criarInvoice(UUID org, UUID userId, DadosEmbarque d, UUID dueId) {
        InvoiceCommand cmd = new InvoiceCommand(null, d.exportador(), null, str(d.importadorId()), d.importador(),
                null, null, d.portoOrigem(), d.portoDestino(), d.incoterm(), null, null, null, null, null, null,
                LocalDate.now(ZONE), null, null, null, null, null, str(d.exportId()), str(dueId), null, null);
        InvoiceView v = invoice.create(org, userId, cmd);
        return new DocumentoCriado(UUID.fromString(v.id()), v.invoiceNumber(), v.status());
    }

    @Override
    public DocumentoCriado criarPackingList(UUID org, UUID userId, UUID invoiceId) {
        PackingListView v = packingList.createFromInvoice(org, userId, invoiceId);
        return new DocumentoCriado(UUID.fromString(v.id()), v.packingListNumber(), v.status());
    }

    @Override
    public DocumentoCriado criarBillOfLading(UUID org, UUID userId, DadosEmbarque d, UUID invoiceId, UUID dueId) {
        BlCommand cmd = new BlCommand(null, null, null, str(d.importadorId()), d.importador(), null, null,
                str(d.navioId()), null, null, str(d.transportadoraId()), d.portoOrigem(), d.portoDestino(), null,
                d.containers(), null, d.pesoBrutoKg(), null, null, null, null, str(d.exportId()), str(invoiceId),
                str(dueId), str(d.embarqueId()), null, null);
        BillOfLadingView v = billOfLading.create(org, userId, cmd);
        return new DocumentoCriado(UUID.fromString(v.id()), v.blNumber(), v.status());
    }

    private static DocumentoCriado doDue(DueView v) {
        String numero = first(v.dueNumber(), v.reference());
        return new DocumentoCriado(UUID.fromString(v.id()), numero, v.status());
    }

    private static String first(String preferido, String alternativo) {
        return preferido != null && !preferido.isBlank() ? preferido : alternativo;
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }
}
