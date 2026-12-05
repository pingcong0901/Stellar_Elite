package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.Permission
import com.transitpulse.core.model.PivotDimension
import com.transitpulse.core.model.TrendBucket

/** 第三、四阶段（部门、分行、权限、进阶 / 多维报表、进阶财务、API、优先支持）的界面文案；通过 `strings.advanced` 取用。 */
class AdvancedStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 部门 / 分行 ----------
    val departments = tr("部门", "Departments")
    val department = tr("部门", "Department")
    val branches = tr("分行", "Branches")
    val branch = tr("分行", "Branch")
    val addDepartment = tr("新增部门", "Add department")
    val addBranch = tr("新增分行", "Add branch")
    val editDepartment = tr("编辑部门", "Edit department")
    val editBranch = tr("编辑分行", "Edit branch")
    val name = tr("名称", "Name")
    val note = tr("备注", "Note")
    val address = tr("地址", "Address")
    val phone = tr("电话", "Phone")
    val city = tr("城市", "City")
    val noDepartments = tr("还没有部门。部门用来给司机和车辆分组（例如机场组、包车组），报表可按部门统计。",
        "No departments yet. Use departments to group drivers and vehicles (e.g. airport team, charter team); reports can be grouped by department.")
    val noBranches = tr("还没有分行。分行用来区分不同营业点的订单、司机和车辆，并可限定管理者只管某个分行。",
        "No branches yet. Branches separate orders, drivers and vehicles by location, and managers can be limited to one branch.")
    val unassigned = tr("未指定", "Unassigned")
    val allBranches = tr("全部分行", "All branches")
    val deleteDepartmentHint = tr("删除后，原属该部门的司机和车辆变为“未指定”。", "Drivers and vehicles in this department become unassigned.")
    val deleteBranchHint = tr("删除后，原属该分行的订单、司机和车辆变为“未指定”。", "Orders, drivers and vehicles in this branch become unassigned.")
    fun membersCount(drivers: Int, vehicles: Int) = tr("司机 $drivers · 车辆 $vehicles", "$drivers drivers · $vehicles vehicles")
    val ownerOnlyOrg = tr("部门与分行由企业老板设置。", "Departments and branches are set up by the company owner.")

    // ---------- 权限 ----------
    val permissions = tr("权限", "Permissions")
    val managerPermissions = tr("管理者权限", "Manager permissions")
    val allPermissions = tr("全部权限", "Full access")
    val customPermissions = tr("自定义权限", "Custom permissions")
    val branchScope = tr("负责分行", "Branch scope")
    val permissionsHint = tr("勾选该管理者可以操作的模块；未勾选的模块只能查看或不能使用。限定分行后，只看到并管理该分行的订单、司机和车辆。",
        "Choose which modules this manager can work with. With a branch scope, they only see and manage that branch's orders, drivers and vehicles.")
    fun permission(p: Permission) = when (p) {
        Permission.BOOKINGS -> tr("订单（新建、修改、取消）", "Bookings (create, edit, cancel)")
        Permission.DISPATCH -> tr("派车", "Dispatch")
        Permission.FINANCE -> tr("财务（收款、费用、对账）", "Finance (payments, expenses, reconciliation)")
        Permission.DRIVERS -> tr("司机档案", "Drivers")
        Permission.FLEET -> tr("车辆与保养", "Vehicles & maintenance")
        Permission.SCHEDULE -> tr("排班", "Shifts")
        Permission.REPORTS -> tr("报表", "Reports")
        Permission.FARES -> tr("价格", "Fares")
    }
    fun permissionSummary(count: Int?, branch: String?) = listOfNotNull(
        if (count == null) allPermissions else tr("$count 项权限", "$count permissions"),
        branch?.let { tr("仅 $it", "$it only") },
    ).joinToString(" · ")

    // ---------- 进阶报表 ----------
    val trend = tr("趋势", "Trend")
    val comparePrevious = tr("与上一期比较", "vs previous period")
    fun bucket(b: TrendBucket) = when (b) {
        TrendBucket.DAY -> tr("按日", "Daily")
        TrendBucket.WEEK -> tr("按周", "Weekly")
        TrendBucket.MONTH -> tr("按月", "Monthly")
    }
    val revenue = tr("营收", "Revenue")
    val collected = tr("已收", "Collected")
    val tripCost = tr("行程成本", "Trip costs")
    val expenses = tr("公司费用", "Company expenses")
    val profit = tr("利润", "Profit")
    val bookings = tr("订单", "Bookings")
    val completed = tr("完成", "Completed")
    val distance = tr("里程 (km)", "Distance (km)")
    val noData = tr("这段时间没有数据", "No data for this period")
    fun changeText(rate: Double?) = when {
        rate == null -> "—"
        rate >= 0 -> "▲ " + (rate * 100).toInt() + "%"
        else -> "▼ " + (-rate * 100).toInt() + "%"
    }

    // ---------- 多维报表 ----------
    val multiReport = tr("多维分析", "Multi-dimensional")
    val rowDimension = tr("行", "Rows")
    val colDimension = tr("列", "Columns")
    val none = tr("不分列", "None")
    val metric = tr("指标", "Metric")
    val total = tr("合计", "Total")
    fun dimension(d: PivotDimension) = when (d) {
        PivotDimension.DRIVER -> tr("司机", "Driver")
        PivotDimension.VEHICLE -> tr("车辆", "Vehicle")
        PivotDimension.SERVICE -> tr("服务类型", "Service")
        PivotDimension.DEPARTMENT -> tr("部门", "Department")
        PivotDimension.BRANCH -> tr("分行", "Branch")
        PivotDimension.MONTH -> tr("月份", "Month")
        PivotDimension.CUSTOMER -> tr("客户", "Customer")
        PivotDimension.CITY -> tr("城市", "City")
    }

    // ---------- 进阶财务 ----------
    val advancedFinance = tr("进阶财务", "Advanced finance")
    val receivables = tr("应收账款", "Receivables")
    val aging = tr("账龄", "Aging")
    val outstanding = tr("未收", "Outstanding")
    val days0to30 = tr("0–30 天", "0–30 days")
    val days31to60 = tr("31–60 天", "31–60 days")
    val days61to90 = tr("61–90 天", "61–90 days")
    val days90plus = tr("90 天以上", "90+ days")
    val oldest = tr("最早", "Oldest")
    fun ordersCount(n: Long) = tr("$n 张订单", "$n bookings")
    val noReceivables = tr("没有未收的款项", "Nothing outstanding")
    val reconcile = tr("对账收款", "Reconcile")
    val reconcileHint = tr("勾选客户已付清的订单，一次标记为已收款。途脉只做记录，不经手任何款项。",
        "Tick the bookings this customer has paid and mark them as paid in one go. Transit Pulse only records; it never handles money.")
    val markPaid = tr("标记为已收", "Mark as paid")
    val paymentMethod = tr("收款方式", "Payment method")
    val paymentNote = tr("备注（例如对账单号）", "Note (e.g. statement no.)")
    fun reconciled(n: Int) = tr("已标记 $n 张订单为已收", "Marked $n bookings as paid")
    val vehicleProfit = tr("单车利润", "Profit per vehicle")
    val trips = tr("行程", "Trips")
    val revenuePerKm = tr("每公里营收", "Revenue / km")
    val statement = tr("对账单", "Statement")
    val exportStatement = tr("导出对账单", "Export statement")
    val selectAll = tr("全选", "Select all")

    // ---------- API ----------
    val apiIntegration = tr("API 整合", "API integration")
    val apiKeys = tr("API 密钥", "API keys")
    val createKey = tr("生成密钥", "Create key")
    val keyName = tr("用途（例如 ERP）", "Purpose (e.g. ERP)")
    val allowWrite = tr("允许新建订单", "Allow creating bookings")
    val readOnly = tr("只读", "Read only")
    val readWrite = tr("可写", "Read & write")
    val revoke = tr("停用", "Revoke")
    val revoked = tr("已停用", "Revoked")
    val lastUsed = tr("最近使用", "Last used")
    val neverUsed = tr("未使用", "Never used")
    val keyCreatedTitle = tr("请立即复制并妥善保存", "Copy and store it now")
    val keyCreatedHint = tr("出于安全考虑，密钥只显示这一次。遗失后请停用并重新生成。",
        "For security the key is shown only once. If you lose it, revoke it and create a new one.")
    val copy = tr("复制", "Copy")
    val copied = tr("已复制", "Copied")
    val revokeConfirm = tr("停用后使用该密钥的系统将立即无法访问。", "Systems using this key will lose access immediately.")
    val apiDocsTitle = tr("调用方式", "How to call")
    val apiDocs = tr(
        "在请求头加入 x-api-key: <密钥>。\nGET /bookings?from=&to=&status=\nGET /drivers\nGET /vehicles\nGET /report?from=&to=\nPOST /bookings（需“可写”密钥）\n每把密钥每分钟最多 120 次请求。",
        "Send the header x-api-key: <key>.\nGET /bookings?from=&to=&status=\nGET /drivers\nGET /vehicles\nGET /report?from=&to=\nPOST /bookings (write key)\nUp to 120 requests per minute per key.",
    )
    val noKeys = tr("还没有密钥。生成后可让 ERP、会计或自建系统读取订单、司机、车辆和报表。",
        "No keys yet. Create one to let your ERP, accounting or in-house system read bookings, drivers, vehicles and reports.")

    // ---------- 优先支持 ----------
    val prioritySupport = tr("优先技术支持", "Priority support")
    val prioritySupportHint = tr("你的套餐包含优先技术支持：来信请注明企业名称，我们会优先处理。",
        "Your plan includes priority support: mention your company name and we'll handle it first.")
    val priorityBadge = tr("优先", "Priority")

    // ---------- 错误 ----------
    val noPermission = tr("你没有该操作的权限，请联系企业老板开通", "You don't have permission for this. Ask the company owner.")
    val branchScopeError = tr("只能管理你负责的分行", "You can only manage your own branch")

    companion object {
        private val zhStrings = AdvancedStrings(AppLanguage.ZH)
        private val enStrings = AdvancedStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) zhStrings else enStrings
    }
}

val Strings.advanced: AdvancedStrings get() = AdvancedStrings.of(language)
