package org.nsoft.procure.survey.setup;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.*;
import org.compiere.process.SvrProcess;
import org.compiere.util.CacheMgt;
import org.compiere.util.DB;
import org.compiere.util.DisplayType;
import org.compiere.util.Trx;
import org.nsoft.procure.survey.process.*;

/** Membuat tabel, window, menu, workflow, dan document type. Aman dijalankan ulang (System Administrator). */
public class NSPSetup extends SvrProcess {
	private static final String ENTITY = "U";

	private final Map<String, Integer> references = new HashMap<>();
	private final Map<String, Integer> processes = new HashMap<>();
	private final Map<String, Integer> rules = new HashMap<>();
	private final Map<String, MTable> tables = new HashMap<>();

	@Override
	protected void prepare() {}

	@Override
	protected String doIt() throws Exception {
		if (getAD_Client_ID() != 0)
			throw new AdempiereException("Jalankan setup dengan login System Administrator");
		createLists();
		createDocBaseTypes();
		createRules();
		createProcesses();
		for (Dictionary.Table def : Dictionary.TABLES)
			tables.put(def.name(), createTable(def));
		createUserReference();
		List<MColumn> added = new ArrayList<>();
		for (Dictionary.Table def : Dictionary.TABLES)
			createColumns(def, tables.get(def.name()));
		for (Dictionary.Table def : Dictionary.TABLES)
			added.addAll(syncDatabase(tables.get(def.name())));
		for (MColumn column : added)
			addForeignKey(column);
		for (String[] r : Dictionary.COLUMN_RULES)
			DB.executeUpdateEx("UPDATE AD_Column SET AD_Val_Rule_ID=? WHERE AD_Column_ID=?",
					new Object[] { rules.get(r[2]), columnId(tables.get(r[0]), r[1]) }, get_TrxName());
		createProcessParameters();
		createWindows();
		createWorkflows();
		createNumbering();
		createReportViews();
		createReports();
		CacheMgt.get().reset();
		return "Setup selesai. Jalankan Role Access Update, lalu logout dan login kembali.";
	}

	private int find(String table, String where, Object... params) {
		return DB.getSQLValueEx(get_TrxName(), "SELECT MAX(" + table + "_ID) FROM " + table + " WHERE " + where, params);
	}

	// ---------- referensi

	private MReference reference(String name, String validationType) {
		MReference ref = new MReference(getCtx(), 0, get_TrxName());
		ref.setName(name);
		ref.setValidationType(validationType);
		ref.setEntityType(ENTITY);
		ref.saveEx();
		return ref;
	}

	private void refList(int referenceId, String value, String name) {
		if (DB.getSQLValueEx(get_TrxName(), "SELECT COUNT(*) FROM AD_Ref_List WHERE AD_Reference_ID=? AND Value=?",
				referenceId, value) > 0) {
			// label yang berubah (mis. Peralatan -> Tools) ikut diperbarui
			DB.executeUpdateEx("UPDATE AD_Ref_List SET Name=? WHERE AD_Reference_ID=? AND Value=? AND EntityType=?",
					new Object[] { name, referenceId, value, ENTITY }, get_TrxName());
			return;
		}
		MRefList entry = new MRefList(getCtx(), 0, get_TrxName());
		entry.setAD_Reference_ID(referenceId);
		entry.setValue(value);
		entry.setName(name);
		entry.setEntityType(ENTITY);
		entry.saveEx();
	}

	private void createLists() {
		for (String[] list : Dictionary.LISTS) {
			int id = find("AD_Reference", "Name=?", list[0]);
			if (id <= 0)
				id = reference(list[0], "L").getAD_Reference_ID();
			references.put(list[0], id);
			for (int i = 1; i < list.length; i++) {
				String[] item = list[i].split("=", 2);
				refList(id, item[0], item[1]);
			}
		}
	}

	/** Referensi bawaan "C_DocType DocBaseType" (183). */
	private void createDocBaseTypes() {
		refList(183, "NWP", "Rencana Kerja");
		refList(183, "NSV", "Survey Procurement");
	}

	private void createUserReference() {
		int id = find("AD_Reference", "Name=?", "NSP_User");
		if (id <= 0) {
			id = reference("NSP_User", "T").getAD_Reference_ID();
			MTable user = MTable.get(getCtx(), "AD_User", get_TrxName());
			MRefTable rt = new MRefTable(getCtx(), 0, get_TrxName());
			rt.setAD_Reference_ID(id);
			rt.setAD_Table_ID(user.getAD_Table_ID());
			rt.setAD_Key(columnId(user, "AD_User_ID"));
			rt.setAD_Display(columnId(user, "Name"));
			rt.setEntityType(ENTITY);
			rt.saveEx();
		}
		references.put("NSP_User", id);
	}

	private void createRules() {
		for (String[] r : Dictionary.RULES) {
			int id = find("AD_Val_Rule", "Name=?", r[0]);
			if (id <= 0) {
				MValRule rule = new MValRule(getCtx(), 0, get_TrxName());
				rule.setName(r[0]);
				rule.setType(MValRule.TYPE_SQL);
				rule.setCode(r[1]);
				rule.setEntityType(ENTITY);
				rule.saveEx();
				id = rule.getAD_Val_Rule_ID();
			}
			// jalankan ulang setup juga memperbarui isi rule
			DB.executeUpdateEx("UPDATE AD_Val_Rule SET Code=? WHERE AD_Val_Rule_ID=?", new Object[] { r[1], id },
					get_TrxName());
			rules.put(r[0], id);
		}
	}

	// ---------- proses

	private void process(String value, String name, Class<?> clazz) {
		int id = find("AD_Process", "Value=?", value);
		if (id <= 0) {
			MProcess p = new MProcess(getCtx(), 0, get_TrxName());
			p.setValue(value);
			p.setName(name);
			if (clazz != null)
				p.setClassname(clazz.getName());
			p.setEntityType(ENTITY);
			p.setAccessLevel(MProcess.ACCESSLEVEL_All);
			p.saveEx();
			id = p.getAD_Process_ID();
		}
		processes.put(value, id);
	}

	private void createProcesses() {
		process("NSP_CopyFromWorkPlan", "Ambil dari Rencana Kerja", CopyFromWorkPlan.class);
		process("NSP_CopyToolTemplate", "Ambil Tools dari Template", CopyToolTemplate.class);
		process("NSP_ConfirmItem", "Konfirmasi Item Survey", ConfirmItem.class);
		process("NSP_GenerateRequisition", "Generate FPB dari Survey", GenerateRequisition.class);
		process("NSP_CreateRoute", "Buat Jalur Survey", CreateRoute.class);
		// tanpa classname: dipasang pada tombol Document Action
		process("NSP_WorkPlan_Workflow", "Process Rencana Kerja", null);
		process("NSP_Survey_Workflow", "Process Survey", null);
	}

	private void createProcessParameters() {
		// parameter lama (urutan 10) digeser dulu: AD_Process_Para unik per (proses, SeqNo)
		copyParameter("NSP_WorkPlan_ID", "Rencana Kerja", 30, DisplayType.ChosenMultipleSelectionTable, null,
				"NSP_WorkPlan_Completed");
		copyParameter("NSP_DateFrom", "Tanggal RK Dari", 10, DisplayType.Date,
				"@SQL=SELECT TRUNC(getDate(),'MM') FROM AD_System", null);
		copyParameter("NSP_DateTo", "Tanggal RK Sampai", 20, DisplayType.Date, "@#Date@", null);
		// identifier agar daftar pilihan menampilkan nomor, tanggal, dan keterangan
		int seq = 0;
		for (String name : new String[] { "DocumentNo", "DateDoc", "Description" }) {
			seq += 10;
			DB.executeUpdateEx("UPDATE AD_Column SET IsIdentifier='Y', SeqNo=? WHERE AD_Column_ID=?",
					new Object[] { seq, columnId(tables.get("NSP_WorkPlan"), name) }, get_TrxName());
		}
		toolParameter("NSP_ToolTemplate_ID", "Template Tools", 10, DisplayType.ChosenMultipleSelectionTable,
				"NSP_ToolTemplate_Active", true);
		toolParameter("NSP_WorkPlanScope_ID", "Ruang Lingkup", 20, DisplayType.TableDir, "NSP_Scope_OfPlan", false);
		parameter("NSP_GenerateRequisition", "M_PriceList_ID", "Price List Pembelian", "NSP_PurchasePriceList");
	}

	/** Membuat atau memperbarui parameter proses "Ambil dari Rencana Kerja". */
	private void copyParameter(String column, String label, int seqNo, int reference, String defaultValue,
			String rule) {
		int processId = processes.get("NSP_CopyFromWorkPlan");
		int id = find("AD_Process_Para", "AD_Process_ID=? AND ColumnName=?", processId, column);
		MProcessPara para = id > 0 ? new MProcessPara(getCtx(), id, get_TrxName())
				: new MProcessPara(new MProcess(getCtx(), processId, get_TrxName()));
		para.setSeqNo(seqNo);
		para.setColumnName(column);
		para.setName(label);
		para.setIsCentrallyMaintained(false);
		para.setAD_Reference_ID(reference);
		para.setAD_Val_Rule_ID(rule == null ? 0 : rules.get(rule));
		para.setDefaultValue(defaultValue);
		para.setIsMandatory(true);
		para.setFieldLength(reference == DisplayType.Date ? 7 : 2000);
		para.setEntityType(ENTITY);
		saveParameter(para, reference);
	}

	/**
	 * MProcessPara.beforeSave memanggil MProcess.get() (cache, di luar transaksi) untuk parameter
	 * multi-pilih baru, sehingga proses yang belum di-commit terbaca null. Simpan dulu sebagai TableDir,
	 * lalu ganti referensinya.
	 */
	private void saveParameter(MProcessPara para, int reference) {
		if (para.is_new() && DisplayType.isChosenMultipleSelection(reference)) {
			para.setAD_Reference_ID(DisplayType.TableDir);
			para.saveEx();
		}
		para.setAD_Reference_ID(reference);
		para.saveEx();
	}

	private void toolParameter(String column, String label, int seqNo, int reference, String rule,
			boolean mandatory) {
		int processId = processes.get("NSP_CopyToolTemplate");
		if (find("AD_Process_Para", "AD_Process_ID=? AND ColumnName=?", processId, column) > 0)
			return;
		MProcessPara para = new MProcessPara(new MProcess(getCtx(), processId, get_TrxName()));
		para.setSeqNo(seqNo);
		para.setColumnName(column);
		para.setName(label);
		para.setIsCentrallyMaintained(false);
		para.setAD_Reference_ID(reference);
		para.setAD_Val_Rule_ID(rules.get(rule));
		para.setIsMandatory(mandatory);
		para.setFieldLength(reference == DisplayType.TableDir ? 10 : 2000);
		para.setEntityType(ENTITY);
		saveParameter(para, reference);
	}

	private void parameter(String processValue, String column, String label, String rule) {
		if (find("AD_Process_Para", "AD_Process_ID=? AND ColumnName=?", processes.get(processValue), column) > 0)
			return;
		MProcessPara para = new MProcessPara(new MProcess(getCtx(), processes.get(processValue), get_TrxName()));
		para.setSeqNo(10);
		para.setColumnName(column);
		para.setName(label);
		para.setAD_Reference_ID(DisplayType.TableDir);
		para.setAD_Val_Rule_ID(rules.get(rule));
		para.setFieldLength(10);
		para.setEntityType(ENTITY);
		para.saveEx();
	}

	// ---------- tabel & kolom

	private MTable createTable(Dictionary.Table def) {
		int id = find("AD_Table", "TableName=?", def.name());
		if (id > 0)
			return new MTable(getCtx(), id, get_TrxName());
		MTable table = new MTable(getCtx(), 0, get_TrxName());
		table.setTableName(def.name());
		table.setName(def.label());
		table.setEntityType(ENTITY);
		table.setAccessLevel(MTable.ACCESSLEVEL_ClientPlusOrganization);
		table.saveEx();
		// kunci dan kolom standar dibuat lebih dulu agar bisa dirujuk
		column(table, def.name() + "_ID|" + def.label() + "|id|MR", true);
		column(table, "AD_Client_ID|Client|fk|MKR D=@#AD_Client_ID@", false);
		column(table, "AD_Org_ID|Organization|fk|M D=@#AD_Org_ID@", false);
		column(table, "IsActive|Active|y| D=Y", false);
		return table;
	}

	private void createColumns(Dictionary.Table def, MTable table) {
		for (String spec : def.columns())
			column(table, spec.replace("btn:WORKFLOW", "btn:" + def.name() + "_Workflow"), false);
		column(table, def.name() + "_UU|" + def.name() + "_UU|s36|R", false);
		for (String standard : new String[] { "Created|Created|dt|MKR", "Updated|Updated|dt|MR",
				"CreatedBy|Created By|user|MKR", "UpdatedBy|Updated By|user|MR" })
			column(table, standard, false);
	}

	private int columnId(MTable table, String columnName) {
		return find("AD_Column", "AD_Table_ID=? AND UPPER(ColumnName)=UPPER(?)", table.getAD_Table_ID(), columnName);
	}

	private void column(MTable table, String spec, boolean isKey) {
		String[] part = spec.split("\\|", 4);
		String name = part[0];
		if (columnId(table, name) > 0)
			return;
		String type = part[2];
		String flags = part.length > 3 ? part[3] : "";
		String defaultValue = null;
		int d = flags.indexOf("D=");
		if (d >= 0) {
			defaultValue = flags.substring(d + 2);
			flags = flags.substring(0, d);
		}

		M_Element element = M_Element.get(getCtx(), name, get_TrxName());
		if (element == null) {
			element = new M_Element(getCtx(), name, ENTITY, get_TrxName());
			element.setName(part[1]);
			element.setPrintName(part[1]);
			element.saveEx();
		}
		MColumn column = new MColumn(table);
		column.setColumnName(element.getColumnName());
		column.setAD_Element_ID(element.getAD_Element_ID());
		column.setName(element.getName());
		column.setEntityType(ENTITY);
		column.setIsKey(isKey);
		column.setIsMandatory(flags.contains("M"));
		column.setIsIdentifier(flags.contains("I"));
		column.setIsParent(flags.contains("P"));
		column.setIsUpdateable(!isKey && !flags.contains("P") && !flags.contains("K"));
		column.setIsAlwaysUpdateable(flags.contains("U"));
		column.setIsSelectionColumn(name.equals("DocumentNo") || name.equals("DocStatus"));
		column.setDefaultValue(defaultValue);

		int length = 10;
		int reference;
		if (type.equals("id")) reference = DisplayType.ID;
		else if (type.equals("fk")) reference = DisplayType.TableDir;
		else if (type.equals("search")) reference = DisplayType.Search;
		else if (type.equals("assign")) reference = DisplayType.Assignment;
		else if (type.equals("t")) { reference = DisplayType.Text; length = 2000; }
		else if (type.equals("i")) reference = DisplayType.Integer;
		else if (type.equals("n")) reference = DisplayType.Number;
		else if (type.equals("qty")) reference = DisplayType.Quantity;
		else if (type.equals("amt")) reference = DisplayType.CostPrice;
		else if (type.equals("d")) { reference = DisplayType.Date; length = 7; }
		else if (type.equals("dt")) { reference = DisplayType.DateTime; length = 7; }
		else if (type.equals("y")) { reference = DisplayType.YesNo; length = 1; }
		else if (type.equals("user")) {
			reference = DisplayType.Search;
			column.setAD_Reference_Value_ID(references.get("NSP_User"));
		} else if (type.startsWith("l:")) {
			reference = DisplayType.List;
			String key = type.substring(2);
			// "#131" = referensi bawaan iDempiere
			column.setAD_Reference_Value_ID(key.startsWith("#") ? Integer.parseInt(key.substring(1)) : references.get(key));
			length = name.equals("PriorityRule") ? 1 : 2;
		} else if (type.startsWith("btn:")) {
			reference = DisplayType.Button;
			column.setAD_Process_ID(processes.get(type.substring(4)));
			length = 1;
			if (name.equals("DocAction")) {
				column.setAD_Reference_Value_ID(135);
				length = 2;
			}
		} else if (type.startsWith("s")) {
			reference = DisplayType.String;
			length = Integer.parseInt(type.substring(1));
		} else
			throw new AdempiereException("Tipe tidak dikenal: " + type);
		column.setAD_Reference_ID(reference);
		column.setFieldLength(length);
		column.saveEx();
	}

	// ---------- database

	private List<MColumn> syncDatabase(MTable table) throws SQLException {
		List<String> existing = new ArrayList<>();
		DatabaseMetaData md = Trx.get(get_TrxName(), false).getConnection().getMetaData();
		try (ResultSet rs = md.getColumns(DB.getDatabase().getCatalog(), DB.getDatabase().getSchema(),
				table.getTableName().toLowerCase(), null)) {
			while (rs.next())
				existing.add(rs.getString("COLUMN_NAME").toLowerCase());
		}
		List<MColumn> added = new ArrayList<>();
		MColumn[] columns = table.getColumns(true);
		if (existing.isEmpty()) {
			run(table.getSQLCreate());
			try (Statement statement = Trx.get(get_TrxName(), false).getConnection().createStatement()) {
				statement.execute("CREATE UNIQUE INDEX " + table.getTableName() + "_uuidx ON " + table.getTableName()
						+ " (" + table.getTableName() + "_UU)");
			}
			added.addAll(List.of(columns));
		} else {
			for (MColumn column : columns) {
				if (existing.contains(column.getColumnName().toLowerCase()))
					continue;
				run(column.getSQLAdd(table));
				added.add(column);
			}
		}
		return added;
	}

	private void addForeignKey(MColumn column) throws Exception {
		MTable table = MTable.get(getCtx(), column.getAD_Table_ID(), get_TrxName());
		DatabaseMetaData md = Trx.get(get_TrxName(), false).getConnection().getMetaData();
		String sql = MColumn.getForeignKeyConstraintSql(md, DB.getDatabase().getCatalog(), DB.getDatabase().getSchema(),
				table.getTableName().toLowerCase(), table, column, false);
		if (sql != null && !sql.isEmpty())
			run(sql);
	}

	private void run(String sql) {
		for (String statement : sql.split(DB.SQLSTATEMENT_SEPARATOR))
			if (!statement.isBlank())
				DB.executeUpdateEx(statement, get_TrxName());
	}

	// ---------- window & menu

	private void createWindows() {
		int folder = find("AD_Menu", "Name='Procurement Survey' AND IsSummary='Y'");
		if (folder <= 0) {
			MMenu menu = new MMenu(getCtx(), 0, get_TrxName());
			menu.setName("Procurement Survey");
			menu.setIsSummary(true);
			menu.setEntityType(ENTITY);
			menu.saveEx();
			folder = menu.getAD_Menu_ID();
		}
		window("Rencana Kerja", Dictionary.WORKPLAN_TABS, folder, 10);
		window("Template Tools", Dictionary.TOOLTEMPLATE_TABS, folder, 25);
		window("Survey Procurement", Dictionary.SURVEY_TABS, folder, 20);
		int setup = find("AD_Menu", "AD_Process_ID IN (SELECT AD_Process_ID FROM AD_Process WHERE Classname=?)",
				getClass().getName());
		if (setup > 0)
			moveMenu(setup, folder, 90);
	}

	private void window(String name, List<Dictionary.Tab> tabs, int folder, int menuSeq) {
		int id = find("AD_Window", "Name=?", name);
		MWindow window = new MWindow(getCtx(), Math.max(id, 0), get_TrxName());
		if (id <= 0) {
			window.setName(name);
			window.setWindowType(MWindow.WINDOWTYPE_Maintain);
			window.setEntityType(ENTITY);
			window.setIsSOTrx(false);
			window.saveEx();
		}
		int seq = 10;
		for (Dictionary.Tab def : tabs) {
			MTable table = tables.get(def.table());
			tab(window, def, table, seq);
			seq += 10;
			if (table.getAD_Window_ID() <= 0) {
				table.setAD_Window_ID(window.getAD_Window_ID());
				table.saveEx();
			}
		}
		int menuId = find("AD_Menu", "AD_Window_ID=?", window.getAD_Window_ID());
		if (menuId <= 0) {
			MMenu menu = new MMenu(getCtx(), 0, get_TrxName());
			menu.setName(name);
			menu.setAction("W");
			menu.setAD_Window_ID(window.getAD_Window_ID());
			menu.setEntityType(ENTITY);
			menu.saveEx();
			menuId = menu.getAD_Menu_ID();
		}
		moveMenu(menuId, folder, menuSeq);
	}

	private void tab(MWindow window, Dictionary.Tab def, MTable table, int seqNo) {
		String type = def.resourceType();
		// dua tab boleh memakai tabel yang sama, jadi dibedakan dengan nama
		if (type != null)
			DB.executeUpdateEx("UPDATE AD_Tab SET Name=? WHERE AD_Window_ID=? AND AD_Table_ID=? AND Name=?",
					new Object[] { def.name(), window.getAD_Window_ID(), table.getAD_Table_ID(),
							"MT".equals(type) ? "Resource" : "Peralatan" }, get_TrxName());
		int id = find("AD_Tab", "AD_Window_ID=? AND AD_Table_ID=? AND Name=?", window.getAD_Window_ID(),
				table.getAD_Table_ID(), def.name());
		MTab tab = id > 0 ? new MTab(getCtx(), id, get_TrxName()) : new MTab(window);
		if (id <= 0) {
			tab.setName(def.name());
			tab.setAD_Table_ID(table.getAD_Table_ID());
			tab.setSeqNo(seqNo);
			tab.setTabLevel(def.level());
			tab.setIsSingleRow(def.level() == 0);
			tab.setEntityType(ENTITY);
			if (def.table().equals("NSP_SurveyLine"))
				tab.setReadOnlyLogic("@M_RequisitionLine_ID:0@>0");
			tab.saveEx();
		} else if (tab.getSeqNo() != seqNo) {
			// tab lama bergeser bila ada tab baru disisipkan sebelumnya
			tab.setSeqNo(seqNo);
			tab.saveEx();
		}
		if (type != null) {
			tab.setWhereClause(def.table() + ".NSP_ResourceType='" + type + "'");
			tab.saveEx();
		}
		// field Asset Alat dari versi sebelumnya dibuang: unit yang diperbaiki ada di Ruang Lingkup
		if (def.table().equals("NSP_WorkPlanLine")) {
			int stale = find("AD_Field", "AD_Tab_ID=? AND AD_Column_ID IN (SELECT AD_Column_ID FROM AD_Column"
					+ " WHERE ColumnName='A_Asset_ID')", tab.getAD_Tab_ID());
			if (stale > 0)
				new MField(getCtx(), stale, get_TrxName()).deleteEx(true);
		}
		Dictionary.Table dictionary = Dictionary.TABLES.stream().filter(t -> t.name().equals(def.table()))
				.findFirst().orElseThrow();
		List<String> specs = new ArrayList<>();
		specs.add("AD_Client_ID|Client|fk|R");
		specs.add("AD_Org_ID|Organization|fk|");
		specs.addAll(dictionary.columns());
		specs.add("IsActive|Active|y|");
		// wajib ada (tersembunyi): tanpa field kunci, GridTable tidak bisa update record atau menautkan tab anak
		String keyColumn = def.table() + "_ID";
		String uuidColumn = def.table() + "_UU";
		specs.add(keyColumn + "|" + keyColumn + "|id|");
		specs.add(uuidColumn + "|" + uuidColumn + "|s36|");
		int seq = 0;
		for (String spec : specs) {
			String[] part = spec.split("\\|", 4);
			int columnId = columnId(table, part[0]);
			int fieldId = find("AD_Field", "AD_Tab_ID=? AND AD_Column_ID=?", tab.getAD_Tab_ID(), columnId);
			if (fieldId > 0) {
				seq = new MField(getCtx(), fieldId, get_TrxName()).getSeqNo();
				continue;
			}
			// field baru pada tab lama diselipkan tepat setelah field sebelumnya
			seq += id > 0 ? 5 : 10;
			MColumn column = new MColumn(getCtx(), columnId, get_TrxName());
			String flags = part.length > 3 ? part[3].split("D=")[0] : "";
			MField field = new MField(tab);
			field.setColumn(column);
			field.setEntityType(ENTITY);
			field.setIsCentrallyMaintained(false);
			field.setName("EQ".equals(type) && part[0].equals("QtyStock") ? "Qty Tersedia" : part[1]);
			field.setIsReadOnly(flags.contains("R"));
			boolean typeField = type != null && part[0].equals("NSP_ResourceType");
			if (typeField)
				field.setDefaultValue(type);
			boolean hidden = typeField || part[0].equals(keyColumn) || part[0].equals(uuidColumn);
			field.setIsDisplayed(!hidden);
			field.setIsDisplayedGrid(!hidden && column.getAD_Reference_ID() != DisplayType.Button);
			field.setSeqNo(seq);
			field.setSeqNoGrid(seq);
			field.setColumnSpan(column.getFieldLength() >= 60 ? 5 : 2);
			if (column.getAD_Reference_ID() == DisplayType.Text)
				field.setNumLines(2);
			field.saveEx();
		}
	}

	private void moveMenu(int menuId, int parentId, int seqNo) {
		DB.executeUpdateEx("UPDATE AD_TreeNodeMM SET Parent_ID=?, SeqNo=? WHERE Node_ID=? AND AD_Tree_ID IN"
				+ " (SELECT AD_Tree_ID FROM AD_Tree WHERE TreeType='MM' AND AD_Client_ID=0)",
				new Object[] { parentId, seqNo, menuId }, get_TrxName());
	}

	// ---------- laporan

	/** View dibuat ulang setiap setup; JDBC langsung agar SQL tidak diubah konverter Oracle. */
	private void createReportViews() throws SQLException {
		boolean partialImport = DB.getSQLValueEx(get_TrxName(), "SELECT COUNT(*) FROM information_schema.columns"
				+ " WHERE table_schema=current_schema() AND table_name='c_orderline'"
				+ " AND column_name='m_requisitionline_id'") > 0;
		try (Statement statement = Trx.get(get_TrxName(), false).getConnection().createStatement()) {
			for (String view : ReportViews.NAMES)
				statement.execute("DROP VIEW IF EXISTS " + view);
			statement.execute(partialImport ? ReportViews.LINK_REACT : ReportViews.LINK_NATIVE);
			statement.execute(ReportViews.PLAN_REALIZATION);
			statement.execute(ReportViews.OUTSIDE_PLAN);
		}
		addLog("View laporan dibuat, tautan FPB-PO: " + (partialImport ? "import parsial" : "bawaan"));
	}

	private void createReports() {
		int folder = find("AD_Menu", "Name='Procurement Survey' AND IsSummary='Y'");
		int process = report("NSP_PlanRealization", ReportViews.PLAN_TABLE, "DocumentNo, Line", folder, 30);
		reportParameter(process, 10, "DateDoc", "Tanggal RK", DisplayType.Date, true);
		reportParameter(process, 20, "C_Activity_ID", "Departemen", DisplayType.TableDir, false);
		reportParameter(process, 30, "NSP_ResultStatus", "Status Hasil", DisplayType.List, false);
		reportParameter(process, 40, "NSP_ResourceType", "Jenis Kebutuhan", DisplayType.List, false);
		process = report("NSP_OutsidePlan", ReportViews.OUTSIDE_TABLE, "NSP_Month, C_Activity_ID", folder, 40);
		reportParameter(process, 10, "NSP_Month", "Bulan", DisplayType.Date, true);
		reportParameter(process, 20, "C_Activity_ID", "Departemen", DisplayType.TableDir, false);
	}

	/** AD_Table (view), Report View, proses laporan, dan menu. */
	private int report(String value, Dictionary.Table def, String orderBy, int folder, int menuSeq) {
		int tableId = find("AD_Table", "TableName=?", def.name());
		MTable table = new MTable(getCtx(), Math.max(tableId, 0), get_TrxName());
		if (tableId <= 0) {
			table.setTableName(def.name());
			table.setName(def.label());
			table.setEntityType(ENTITY);
			table.setAccessLevel(MTable.ACCESSLEVEL_ClientPlusOrganization);
			table.setIsView(true);
			table.saveEx();
		}
		for (String spec : def.columns())
			column(table, spec, false);

		int viewId = find("AD_ReportView", "Name=?", def.label());
		if (viewId <= 0) {
			X_AD_ReportView view = new X_AD_ReportView(getCtx(), 0, get_TrxName());
			view.setName(def.label());
			view.setAD_Table_ID(table.getAD_Table_ID());
			view.setOrderByClause(orderBy);
			view.setEntityType(ENTITY);
			view.saveEx();
			viewId = view.getAD_ReportView_ID();
		}

		process(value, def.label(), null);
		int processId = processes.get(value);
		MProcess report = new MProcess(getCtx(), processId, get_TrxName());
		report.setIsReport(true);
		report.setAD_ReportView_ID(viewId);
		report.saveEx();

		int menuId = find("AD_Menu", "AD_Process_ID=?", processId);
		if (menuId <= 0) {
			MMenu menu = new MMenu(getCtx(), 0, get_TrxName());
			menu.setName(def.label());
			menu.setAction("R");
			menu.setAD_Process_ID(processId);
			menu.setEntityType(ENTITY);
			menu.saveEx();
			menuId = menu.getAD_Menu_ID();
		}
		moveMenu(menuId, folder, menuSeq);
		return processId;
	}

	private void reportParameter(int processId, int seqNo, String column, String label, int reference,
			boolean range) {
		if (find("AD_Process_Para", "AD_Process_ID=? AND ColumnName=?", processId, column) > 0)
			return;
		MProcessPara para = new MProcessPara(new MProcess(getCtx(), processId, get_TrxName()));
		para.setSeqNo(seqNo);
		para.setColumnName(column);
		para.setName(label);
		para.setIsCentrallyMaintained(false);
		para.setAD_Reference_ID(reference);
		if (reference == DisplayType.List)
			para.setAD_Reference_Value_ID(references.get(column));
		para.setIsRange(range);
		para.setFieldLength(reference == DisplayType.Date ? 7 : 10);
		para.setEntityType(ENTITY);
		para.saveEx();
	}

	// ---------- workflow & penomoran

	private void createWorkflows() {
		for (String name : new String[] { "NSP_WorkPlan", "NSP_Survey" }) {
			MTable table = tables.get(name);
			int workflowId = WorkflowBuilder.create(getCtx(), get_TrxName(), table, columnId(table, "IsApproved"));
			MProcess p = new MProcess(getCtx(), processes.get(name + "_Workflow"), get_TrxName());
			p.setAD_Workflow_ID(workflowId);
			p.saveEx();
		}
	}

	/** Per tenant: sequence bulanan dan document type. Jalankan ulang setelah menambah tenant. */
	private void createNumbering() {
		for (int clientId : DB.getIDsEx(get_TrxName(),
				"SELECT AD_Client_ID FROM AD_Client WHERE AD_Client_ID>0 AND IsActive='Y'")) {
			if (DB.getSQLValueEx(get_TrxName(), "SELECT COUNT(*) FROM GL_Category WHERE AD_Client_ID=?", clientId) == 0) {
				addLog("Document type dilewati: tenant " + clientId + " belum punya GL Category");
				continue;
			}
			// context tenant: client dan akses Document Action mengikuti tenant
			Properties tenant = new Properties();
			tenant.setProperty("#AD_Client_ID", String.valueOf(clientId));
			tenant.setProperty("#AD_User_ID", String.valueOf(getAD_User_ID()));
			for (String[] def : Dictionary.DOCTYPES) {
				if (DB.getSQLValueEx(get_TrxName(), "SELECT COUNT(*) FROM C_DocType WHERE AD_Client_ID=? AND Name=?",
						clientId, def[1]) > 0)
					continue;
				MSequence sequence = new MSequence(tenant, clientId, "DocumentNo_" + def[1], 1, get_TrxName());
				sequence.setPrefix(def[2]);
				sequence.setDecimalPattern("0000");
				sequence.setIsAutoSequence(true);
				sequence.setStartNewYear(true);
				sequence.setStartNewMonth(true);
				sequence.setDateColumn("DateDoc");
				sequence.saveEx();
				MDocType docType = new MDocType(tenant, def[0], def[1], get_TrxName());
				docType.setIsSOTrx(false);
				docType.setIsDefault(def[3].equals("Y"));
				docType.setIsDocNoControlled(true);
				docType.setDocNoSequence_ID(sequence.getAD_Sequence_ID());
				docType.saveEx();
			}
		}
	}
}
