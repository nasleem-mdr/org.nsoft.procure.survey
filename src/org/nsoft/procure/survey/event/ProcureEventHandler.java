package org.nsoft.procure.survey.event;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.adempiere.base.event.AbstractEventHandler;
import org.adempiere.base.event.IEventTopics;
import org.compiere.model.MOrderLine;
import org.compiere.model.MRequisition;
import org.compiere.model.MRequisitionLine;
import org.compiere.model.PO;
import org.compiere.util.DB;
import org.nsoft.procure.survey.model.MSurveyLine;
import org.osgi.service.event.Event;

/** Membuka kembali item survey saat FPB batal, dan menjaga harga survey sampai ke PO. */
public class ProcureEventHandler extends AbstractEventHandler {
	@Override
	protected void initialize() {
		registerTableEvent(IEventTopics.DOC_AFTER_VOID, MRequisition.Table_Name);
		registerTableEvent(IEventTopics.PO_BEFORE_DELETE, MRequisitionLine.Table_Name);
		registerTableEvent(IEventTopics.PO_BEFORE_CHANGE, MRequisitionLine.Table_Name);
		registerTableEvent(IEventTopics.PO_BEFORE_CHANGE, MOrderLine.Table_Name);
	}

	@Override
	protected void doHandleEvent(Event event) {
		PO po = getPO(event);
		String topic = event.getTopic();
		if (po instanceof MRequisition requisition) {
			for (MRequisitionLine line : requisition.getLines())
				reopen(line);
		} else if (po instanceof MRequisitionLine line) {
			if (IEventTopics.PO_BEFORE_DELETE.equals(topic))
				reopen(line);
			else if (line.is_ValueChanged("Qty"))
				keepRequisitionPrice(line);
		} else if (po instanceof MOrderLine line) {
			keepOrderPrice(line);
		}
	}

	private void reopen(MRequisitionLine line) {
		for (int id : DB.getIDsEx(line.get_TrxName(),
				"SELECT NSP_SurveyLine_ID FROM NSP_SurveyLine WHERE M_RequisitionLine_ID=?", line.get_ID()))
			new MSurveyLine(line.getCtx(), id, line.get_TrxName()).linkRequisition(0);
	}

	/** Callout FPB mengambil harga price list saat qty diubah: kembalikan ke harga survey. */
	private void keepRequisitionPrice(MRequisitionLine line) {
		BigDecimal price = DB.getSQLValueBDEx(line.get_TrxName(),
				"SELECT MAX(q.Price) FROM NSP_SurveyLine s JOIN NSP_SurveyQuote q ON (q.NSP_SurveyLine_ID=s.NSP_SurveyLine_ID"
				+ " AND q.IsSelected='Y') WHERE s.M_RequisitionLine_ID=?", line.get_ID());
		if (price != null && price.signum() > 0) {
			line.setPriceActual(price);
			line.setLineNetAmt();
		}
	}

	/**
	 * Proses FPB -> PO bawaan membuat baris PO dengan qty 0 (harga price list), menautkan FPB,
	 * lalu mengisi qty. Hanya pada saat qty berubah dari 0 itulah harga survey dipasang.
	 */
	private void keepOrderPrice(MOrderLine line) {
		BigDecimal oldQty = (BigDecimal) line.get_ValueOld("QtyOrdered");
		if (!line.is_ValueChanged("QtyOrdered") || (oldQty != null && oldQty.signum() != 0))
			return;
		String from = " FROM M_RequisitionLine r JOIN NSP_SurveyLine s ON (s.M_RequisitionLine_ID=r.M_RequisitionLine_ID)"
				+ " WHERE r.C_OrderLine_ID=? AND EXISTS (SELECT 1 FROM NSP_SurveyQuote q"
				+ " WHERE q.NSP_SurveyLine_ID=s.NSP_SurveyLine_ID AND q.IsSelected='Y')";
		BigDecimal qty = DB.getSQLValueBDEx(line.get_TrxName(), "SELECT SUM(r.Qty)" + from, line.get_ID());
		if (qty == null || qty.signum() == 0)
			return;
		BigDecimal amount = DB.getSQLValueBDEx(line.get_TrxName(), "SELECT SUM(r.Qty*r.PriceActual)" + from,
				line.get_ID());
		BigDecimal price = amount.divide(qty, 6, RoundingMode.HALF_UP).stripTrailingZeros();
		line.setPriceEntered(price);
		line.setPriceActual(price);
		line.setLineNetAmt();
	}
}
