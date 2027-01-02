package org.nsoft.procure.survey.setup;

import java.util.List;

/**
 * Definisi kamus data. Kolom: "ColumnName|Label|tipe|flag D=default".
 * Flag: M wajib, I identifier, P parent, R field read-only, U selalu bisa diubah, K tidak bisa diubah setelah simpan.
 */
final class Dictionary {
	private Dictionary() {}

	record Table(String name, String label, List<String> columns) {}
	/** resourceType: bila diisi, tab hanya memuat baris jenis tersebut. */
	record Tab(String name, String table, int level, String resourceType) {
		Tab(String name, String table, int level) { this(name, table, level, null); }
	}

	static final String[][] LISTS = {
		{ "NSP_LineStatus", "DR=Draft", "SV=Disurvey", "CF=Dikonfirmasi", "PR=Sudah FPB" },
		{ "NSP_ResourceType", "MT=Material / Sparepart", "EQ=Tools" },
		{ "NSP_ResultStatus", "TC=Tercapai", "SB=Tercapai Sebagian", "TD=Tidak Tercapai" },
		{ "NSP_VisitStatus", "PL=Direncanakan", "VS=Dikunjungi", "CN=Batal" } };

	/** nama -> where clause */
	static final String[][] RULES = {
		{ "NSP_ToolTemplate_Active", "NSP_ToolTemplate.IsActive='Y'" },
		{ "NSP_Scope_OfPlan", "NSP_WorkPlanScope.NSP_WorkPlan_ID=@NSP_WorkPlan_ID@" },
		{ "NSP_DocType_WorkPlan", "C_DocType.DocBaseType='NWP' AND C_DocType.AD_Org_ID IN (0,@AD_Org_ID@)" },
		{ "NSP_DocType_Survey", "C_DocType.DocBaseType='NSV' AND C_DocType.AD_Org_ID IN (0,@AD_Org_ID@)" },
		{ "NSP_Vendor", "C_BPartner.IsVendor='Y'" },
		{ "NSP_PurchasePriceList", "M_PriceList.IsSOPriceList='N'" },
		// dipakai parameter multi-pilih "Ambil dari Rencana Kerja"
		{ "NSP_WorkPlan_Completed", "NSP_WorkPlan.DocStatus='CO'"
			+ " AND NSP_WorkPlan.DateDoc>=TO_DATE('@NSP_DateFrom@','YYYY-MM-DD')"
			+ " AND NSP_WorkPlan.DateDoc<TO_DATE('@NSP_DateTo@','YYYY-MM-DD')+1"
			+ " AND EXISTS (SELECT 1 FROM NSP_WorkPlanLine l WHERE l.NSP_WorkPlan_ID=NSP_WorkPlan.NSP_WorkPlan_ID"
			+ " AND l.IsActive='Y' AND l.QtyBuy>0 AND NOT EXISTS (SELECT 1 FROM NSP_SurveyLine sl"
			+ " JOIN NSP_Survey s ON (s.NSP_Survey_ID=sl.NSP_Survey_ID) WHERE sl.NSP_WorkPlanLine_ID=l.NSP_WorkPlanLine_ID"
			+ " AND sl.IsActive='Y' AND s.DocStatus NOT IN ('VO','RE')))" } };

	private static List<String> document(String... own) {
		List<String> columns = new java.util.ArrayList<>(List.of(
				"DocumentNo|Document No|s30|IKR", "DateDoc|Date|d|M D=@#Date@"));
		columns.addAll(List.of(own));
		columns.addAll(List.of("Description|Description|t|", "DocStatus|Document Status|l:#131|MR D=DR",
				"DocAction|Document Action|btn:WORKFLOW|MU D=CO", "IsApproved|Approved|y|R D=N",
				"Processed|Processed|y|R D=N", "ProcessedOn|Processed On|n|R", "Processing|Process Now|y|R D=N"));
		return columns;
	}

	static final List<Table> TABLES = List.of(
		new Table("NSP_ToolTemplate", "Template Tools", List.of(
			"Name|Nama Template|s120|MI",
			"Description|Description|t|")),
		new Table("NSP_ToolTemplateLine", "Tools dalam Template", List.of(
			"NSP_ToolTemplate_ID|Template Tools|fk|MP",
			"Line|Line No|i|M D=@SQL=SELECT COALESCE(MAX(Line),0)+10 FROM NSP_ToolTemplateLine WHERE NSP_ToolTemplate_ID=@NSP_ToolTemplate_ID@",
			"NSP_ToolName|Nama Alat|s120|MI",
			"M_Product_ID|Product|search|",
			"Qty|Quantity|qty|M D=1",
			"C_UOM_ID|UOM|fk|M D=100",
			"Description|Catatan|t|")),
		new Table("NSP_WorkPlan", "Rencana Kerja", document(
			"C_DocType_ID|Document Type|fk|MK",
			"C_Activity_ID|Departemen|fk|M",
			"AD_User_ID|Pemohon|user|M D=@#AD_User_ID@",
			"M_Warehouse_ID|Warehouse|fk|M D=@#M_Warehouse_ID@",
			"DateFrom|Periode Mulai|d|M D=@#Date@",
			"DateTo|Periode Selesai|d|M D=@#Date@",
			"PriorityRule|Priority|l:#154|M D=5",
			"NSP_CopyTools|Ambil Tools|btn:NSP_CopyToolTemplate|")),
		new Table("NSP_WorkPlanScope", "Ruang Lingkup Rencana Kerja", List.of(
			"NSP_WorkPlan_ID|Rencana Kerja|fk|MP",
			"Line|Line No|i|I",
			"NSP_ScopeName|Lingkup Pekerjaan|s120|MI",
			"A_Asset_ID|Unit / Equipment|search|",
			"LocationName|Nama Lokasi|s120|",
			"NSP_Finding|Identifikasi Awal|t|M",
			"NSP_Target|Hasil yang Diharapkan|t|",
			"Description|Catatan|t|",
			"NSP_ResultStatus|Status Hasil|l:NSP_ResultStatus|U",
			"NSP_Realization|Realisasi / Penyebab|t|U",
			"NSP_FollowUp|Tindak Lanjut|t|U",
			"Processed|Processed|y|R D=N")),
		new Table("NSP_WorkPlanLine", "Resource Rencana Kerja", List.of(
			"NSP_WorkPlan_ID|Rencana Kerja|fk|MP",
			"Line|Line No|i|MI",
			"NSP_WorkPlanScope_ID|Ruang Lingkup|fk|",
			"NSP_ResourceType|Jenis Kebutuhan|l:NSP_ResourceType|MK D=MT",
			"Description|Kebutuhan|t|MI",
			"M_Product_ID|Product|search|",
			"IsNeedSurvey|Perlu Survey|y| D=N",
			"C_UOM_ID|UOM|fk|M",
			"Qty|Quantity|qty|M D=1",
			"QtyAvailable|Stok Tersedia|qty|R",
			"QtyStock|Qty Stok|qty|M D=0",
			"QtyBuy|Qty Beli|qty|M D=0",
			"Processed|Processed|y|R D=N")),
		new Table("NSP_Survey", "Survey Procurement", document(
			"C_DocType_ID|Document Type|fk|MK",
			"DateSurvey|Tanggal Survey|d|M D=@#Date@",
			"AD_User_ID|Purchasing|user|M D=@#AD_User_ID@",
			"Representative_ID|Wakil Departemen|user|M",
			"IsNeedVehicle|Butuh Kendaraan|y| D=N",
			"S_ResourceAssignment_ID|Request Kendaraan|assign|U",
			"NSP_CopyLines|Ambil dari Rencana Kerja|btn:NSP_CopyFromWorkPlan|",
			"NSP_Generate|Generate FPB|btn:NSP_GenerateRequisition|U",
			"NSP_Route|Buat Jalur|btn:NSP_CreateRoute|U")),
		new Table("NSP_SurveyLine", "Item Survey", List.of(
			"NSP_Survey_ID|Survey|fk|MP",
			"Line|Line No|i|I",
			"NSP_WorkPlanLine_ID|Asal Kebutuhan|search|MK",
			"NSP_ResourceType|Jenis Kebutuhan|l:NSP_ResourceType|R",
			"RequestedText|Teks Permintaan|t|RI",
			"M_Product_ID|Product|search|",
			"C_Charge_ID|Charge|fk|",
			"IsNeedSurvey|Perlu Survey|y|R D=N",
			"Qty|Quantity|qty|M D=1",
			"C_UOM_ID|UOM|fk|M",
			"IsNeedConfirm|Perlu Konfirmasi|y| D=N",
			"ConfirmedBy_ID|Dikonfirmasi Oleh|user|R",
			"DateConfirmed|Waktu Konfirmasi|dt|R",
			"LineStatus|Line Status|l:NSP_LineStatus|MR D=DR",
			"M_RequisitionLine_ID|Baris FPB|search|R",
			"Processed|Processed|y|R D=N",
			"NSP_Confirm|Konfirmasi Item|btn:NSP_ConfirmItem|")),
		new Table("NSP_SurveyQuote", "Penawaran", List.of(
			"NSP_SurveyLine_ID|Item Survey|fk|MP",
			"C_BPartner_ID|Vendor|search|MI",
			"Price|Price|amt|MI D=0",
			"NSP_Brand|Merek|s60|",
			"IsSelected|Selected|y| D=N",
			"SelectionReason|Alasan Pilihan|t|")),
		new Table("NSP_SurveyRoute", "Jalur Survey", List.of(
			"NSP_Survey_ID|Survey|fk|MP",
			"SeqNo|Sequence|i|IU",
			"C_BPartner_ID|Vendor|search|IU",
			"LocationName|Nama Lokasi|s120|U",
			"Address1|Alamat|s255|U",
			"PlannedTime|Rencana Jam|dt|U",
			"ActualTime|Realisasi Jam|dt|U",
			"VisitStatus|Status Kunjungan|l:NSP_VisitStatus|MU D=PL",
			"Description|Catatan|t|U")));

	/** tabel.kolom -> rule */
	static final String[][] COLUMN_RULES = {
		{ "NSP_WorkPlanLine", "NSP_WorkPlanScope_ID", "NSP_Scope_OfPlan" },
		{ "NSP_WorkPlan", "C_DocType_ID", "NSP_DocType_WorkPlan" },
		{ "NSP_Survey", "C_DocType_ID", "NSP_DocType_Survey" },
		{ "NSP_SurveyQuote", "C_BPartner_ID", "NSP_Vendor" },
		{ "NSP_SurveyRoute", "C_BPartner_ID", "NSP_Vendor" } };

	static final List<Tab> WORKPLAN_TABS = List.of(
		new Tab("Rencana Kerja", "NSP_WorkPlan", 0),
		new Tab("Ruang Lingkup", "NSP_WorkPlanScope", 1),
		new Tab("Material & Sparepart", "NSP_WorkPlanLine", 1, "MT"),
		new Tab("Tools", "NSP_WorkPlanLine", 1, "EQ"));

	static final List<Tab> TOOLTEMPLATE_TABS = List.of(
		new Tab("Template Tools", "NSP_ToolTemplate", 0),
		new Tab("Daftar Alat", "NSP_ToolTemplateLine", 1));

	static final List<Tab> SURVEY_TABS = List.of(
		new Tab("Survey", "NSP_Survey", 0),
		new Tab("Item", "NSP_SurveyLine", 1),
		new Tab("Penawaran", "NSP_SurveyQuote", 2),
		new Tab("Jalur", "NSP_SurveyRoute", 1));

	/** DocBaseType, nama document type, prefix, default */
	static final String[][] DOCTYPES = {
		{ "NWP", "Rencana Kerja Mekanik", "RK/MEK/@DateDoc<yyMM>@/", "N", "NSP_WorkPlan" },
		{ "NWP", "Rencana Kerja Maintenance", "RK/MTC/@DateDoc<yyMM>@/", "N", "NSP_WorkPlan" },
		{ "NWP", "Rencana Kerja Elektrik", "RK/ELK/@DateDoc<yyMM>@/", "N", "NSP_WorkPlan" },
		{ "NSV", "Survey Procurement", "SV/@DateDoc<yyMM>@/", "Y", "NSP_Survey" } };
}
