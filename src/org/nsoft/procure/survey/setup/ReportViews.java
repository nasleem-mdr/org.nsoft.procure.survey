package org.nsoft.procure.survey.setup;

import java.util.List;

/** View dan definisi laporan evaluasi (PostgreSQL). */
final class ReportViews {
	private ReportViews() {}

	/** Urutan drop: yang bergantung lebih dulu. */
	static final List<String> NAMES = List.of("nsp_rv_outsideplan", "nsp_rv_planrealization", "nsp_rv_reqpo");

	/** FPB -> PO bawaan (M_RequisitionLine.C_OrderLine_ID). */
	static final String LINK_NATIVE = """
		CREATE VIEW nsp_rv_reqpo AS
		SELECT r.M_RequisitionLine_ID, ol.C_OrderLine_ID,
		       r.Qty AS qtypo,
		       r.Qty * ol.PriceActual AS amtpo,
		       ol.QtyDelivered * r.Qty / NULLIF(SUM(r.Qty) OVER (PARTITION BY ol.C_OrderLine_ID), 0) AS qtyreceived
		FROM M_RequisitionLine r
		JOIN C_OrderLine ol ON (ol.C_OrderLine_ID = r.C_OrderLine_ID)
		JOIN C_Order o ON (o.C_Order_ID = ol.C_Order_ID)
		WHERE o.IsSOTrx = 'N' AND o.DocStatus IN ('CO','CL') AND r.IsActive = 'Y'
		""";

	/** FPB -> PO dengan import parsial (C_OrderLine.M_RequisitionLine_ID) plus tautan bawaan. */
	static final String LINK_REACT = """
		CREATE VIEW nsp_rv_reqpo AS
		SELECT ol.M_RequisitionLine_ID, ol.C_OrderLine_ID,
		       ol.QtyOrdered AS qtypo,
		       ol.QtyOrdered * ol.PriceActual AS amtpo,
		       ol.QtyDelivered AS qtyreceived
		FROM C_OrderLine ol
		JOIN C_Order o ON (o.C_Order_ID = ol.C_Order_ID)
		WHERE o.IsSOTrx = 'N' AND o.DocStatus IN ('CO','CL') AND ol.M_RequisitionLine_ID IS NOT NULL
		UNION ALL
		SELECT r.M_RequisitionLine_ID, ol.C_OrderLine_ID,
		       r.Qty,
		       r.Qty * ol.PriceActual,
		       ol.QtyDelivered * r.Qty / NULLIF(SUM(r.Qty) OVER (PARTITION BY ol.C_OrderLine_ID), 0)
		FROM M_RequisitionLine r
		JOIN C_OrderLine ol ON (ol.C_OrderLine_ID = r.C_OrderLine_ID)
		JOIN C_Order o ON (o.C_Order_ID = ol.C_Order_ID)
		WHERE o.IsSOTrx = 'N' AND o.DocStatus IN ('CO','CL') AND r.IsActive = 'Y'
		  AND ol.M_RequisitionLine_ID IS NULL
		""";

	static final String PLAN_REALIZATION = """
		CREATE VIEW nsp_rv_planrealization AS
		WITH sv AS (
		    SELECT sl.NSP_WorkPlanLine_ID,
		           SUM(sl.Qty) AS qtysurvey,
		           COUNT(*) FILTER (WHERE sl.M_Product_ID IS DISTINCT FROM wl.M_Product_ID
		                              AND sl.M_Product_ID IS NOT NULL AND wl.M_Product_ID IS NOT NULL) AS changed,
		           COUNT(*) FILTER (WHERE sl.M_Product_ID IS NOT NULL AND wl.M_Product_ID IS NULL) AS determined
		    FROM NSP_SurveyLine sl
		    JOIN NSP_Survey s ON (s.NSP_Survey_ID = sl.NSP_Survey_ID)
		    JOIN NSP_WorkPlanLine wl ON (wl.NSP_WorkPlanLine_ID = sl.NSP_WorkPlanLine_ID)
		    WHERE sl.IsActive = 'Y' AND s.DocStatus NOT IN ('VO','RE')
		    GROUP BY sl.NSP_WorkPlanLine_ID
		), fpb AS (
		    SELECT sl.NSP_WorkPlanLine_ID, r.M_RequisitionLine_ID, r.Qty, r.LineNetAmt
		    FROM NSP_SurveyLine sl
		    JOIN M_RequisitionLine r ON (r.M_RequisitionLine_ID = sl.M_RequisitionLine_ID)
		    JOIN M_Requisition h ON (h.M_Requisition_ID = r.M_Requisition_ID)
		    WHERE sl.IsActive = 'Y' AND h.DocStatus NOT IN ('VO','RE')
		), rq AS (
		    SELECT NSP_WorkPlanLine_ID, SUM(Qty) AS qtyfpb, SUM(LineNetAmt) AS amtfpb
		    FROM fpb GROUP BY NSP_WorkPlanLine_ID
		), po AS (
		    SELECT f.NSP_WorkPlanLine_ID, SUM(x.qtypo) AS qtypo, SUM(x.amtpo) AS amtpo,
		           SUM(x.qtyreceived) AS qtyreceived,
		           MAX((SELECT MAX(io.MovementDate) FROM M_InOutLine il
		                JOIN M_InOut io ON (io.M_InOut_ID = il.M_InOut_ID)
		                WHERE il.C_OrderLine_ID = x.C_OrderLine_ID AND io.DocStatus IN ('CO','CL'))) AS datereceived
		    FROM fpb f
		    JOIN nsp_rv_reqpo x ON (x.M_RequisitionLine_ID = f.M_RequisitionLine_ID)
		    GROUP BY f.NSP_WorkPlanLine_ID
		)
		SELECT w.AD_Client_ID, w.AD_Org_ID, w.NSP_WorkPlan_ID, w.DocumentNo, w.DateDoc, w.DocStatus,
		       w.C_Activity_ID,
		       sc.NSP_ScopeName, sc.NSP_ResultStatus,
		       l.NSP_WorkPlanLine_ID, l.Line, l.NSP_ResourceType, l.Description, l.M_Product_ID,
		       l.Qty AS NSP_QtyPlan, l.QtyStock, l.QtyBuy,
		       sv.qtysurvey AS NSP_QtySurvey,
		       CASE WHEN sv.NSP_WorkPlanLine_ID IS NULL THEN 'BELUM DISURVEY'
		            WHEN sv.changed > 0 THEN 'BERGANTI'
		            WHEN sv.determined > 0 THEN 'DITENTUKAN SAAT SURVEY'
		            ELSE 'SESUAI' END AS NSP_SurveyResult,
		       rq.qtyfpb AS NSP_QtyFPB, rq.amtfpb AS NSP_AmtFPB, po.qtypo AS NSP_QtyPO, po.amtpo AS NSP_AmtPO,
		       po.qtyreceived AS NSP_QtyReceived, po.datereceived AS NSP_DateReceived,
		       po.datereceived::date - w.DateDoc::date AS NSP_LeadDays
		FROM NSP_WorkPlan w
		JOIN NSP_WorkPlanLine l ON (l.NSP_WorkPlan_ID = w.NSP_WorkPlan_ID AND l.IsActive = 'Y')
		LEFT JOIN NSP_WorkPlanScope sc ON (sc.NSP_WorkPlanScope_ID = l.NSP_WorkPlanScope_ID)
		LEFT JOIN sv ON (sv.NSP_WorkPlanLine_ID = l.NSP_WorkPlanLine_ID)
		LEFT JOIN rq ON (rq.NSP_WorkPlanLine_ID = l.NSP_WorkPlanLine_ID)
		LEFT JOIN po ON (po.NSP_WorkPlanLine_ID = l.NSP_WorkPlanLine_ID)
		WHERE w.DocStatus IN ('CO','CL')
		""";

	static final String OUTSIDE_PLAN = """
		CREATE VIEW nsp_rv_outsideplan AS
		WITH x AS (
		    SELECT o.AD_Client_ID, o.AD_Org_ID, date_trunc('month', o.DateOrdered)::date AS NSP_Month,
		           COALESCE(ol.C_Activity_ID, o.C_Activity_ID) AS C_Activity_ID, ol.LineNetAmt,
		           EXISTS (SELECT 1 FROM nsp_rv_reqpo q
		                   JOIN NSP_SurveyLine sl ON (sl.M_RequisitionLine_ID = q.M_RequisitionLine_ID)
		                   WHERE q.C_OrderLine_ID = ol.C_OrderLine_ID) AS inplan
		    FROM C_Order o
		    JOIN C_OrderLine ol ON (ol.C_Order_ID = o.C_Order_ID)
		    WHERE o.IsSOTrx = 'N' AND o.DocStatus IN ('CO','CL')
		)
		SELECT AD_Client_ID, AD_Org_ID, NSP_Month, C_Activity_ID,
		       COUNT(*) AS NSP_POLines,
		       COUNT(*) FILTER (WHERE NOT inplan) AS NSP_OutsideLines,
		       SUM(LineNetAmt) AS NSP_AmtPO,
		       COALESCE(SUM(LineNetAmt) FILTER (WHERE NOT inplan), 0) AS NSP_AmtOutside,
		       ROUND(100 * COALESCE(SUM(LineNetAmt) FILTER (WHERE NOT inplan), 0) / NULLIF(SUM(LineNetAmt), 0), 1) AS NSP_PctOutside
		FROM x
		GROUP BY AD_Client_ID, AD_Org_ID, NSP_Month, C_Activity_ID
		""";

	static final Dictionary.Table PLAN_TABLE = new Dictionary.Table("NSP_RV_PlanRealization",
			"Rencana vs Realisasi", List.of(
			"AD_Client_ID|Client|fk|", "AD_Org_ID|Organization|fk|",
			"DocumentNo|Document No|s30|I", "DateDoc|Date|d|", "DocStatus|Document Status|l:#131|",
			"C_Activity_ID|Departemen|fk|", "NSP_ScopeName|Lingkup Pekerjaan|s120|",
			"NSP_ResultStatus|Status Hasil|l:NSP_ResultStatus|", "Line|Line No|i|",
			"NSP_ResourceType|Jenis Kebutuhan|l:NSP_ResourceType|", "Description|Kebutuhan|t|", "M_Product_ID|Product|search|",
			"NSP_QtyPlan|Qty Rencana|qty|", "QtyStock|Qty Stok|qty|", "QtyBuy|Qty Beli|qty|",
			"NSP_QtySurvey|Qty Survey|qty|", "NSP_SurveyResult|Hasil Survey|s30|",
			"NSP_QtyFPB|Qty FPB|qty|", "NSP_AmtFPB|Nilai FPB|amt|",
			"NSP_QtyPO|Qty PO|qty|", "NSP_AmtPO|Nilai PO|amt|",
			"NSP_QtyReceived|Qty Diterima|qty|", "NSP_DateReceived|Tanggal Terima|d|",
			"NSP_LeadDays|Hari sampai Diterima|i|"));

	static final Dictionary.Table OUTSIDE_TABLE = new Dictionary.Table("NSP_RV_OutsidePlan",
			"Pembelian di Luar RK", List.of(
			"AD_Client_ID|Client|fk|", "AD_Org_ID|Organization|fk|",
			"NSP_Month|Bulan|d|", "C_Activity_ID|Departemen|fk|",
			"NSP_POLines|Jumlah Baris PO|i|", "NSP_OutsideLines|Baris di Luar RK|i|",
			"NSP_AmtPO|Nilai PO|amt|", "NSP_AmtOutside|Nilai di Luar RK|amt|",
			"NSP_PctOutside|Persen di Luar RK|n|"));
}
