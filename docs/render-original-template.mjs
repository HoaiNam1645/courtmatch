import fs from "node:fs";
import path from "node:path";

const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), "..");
const migrationDir = path.join(root, "backend/src/main/resources/db/migration");
const outputPath = path.resolve(process.argv[2] || path.join(root, "docs/COURTLY-DATABASE-DESIGN-original-format.html"));

const tableOrder = [
  "users", "auth_providers", "password_reset_requests", "roles", "permissions",
  "role_permissions", "user_roles", "player_profiles", "court_owner_profiles",
  "player_availability_slots", "player_preferred_locations", "email_verification_requests",
  "venues", "courts", "venue_images", "services", "venue_services",
  "venue_operating_hours", "court_price_rules", "court_blocks", "favorite_venues",
  "bookings", "booking_items", "booking_status_history",
  "payments", "payment_status_history", "refunds", "booking_disputes",
  "platform_fee_configs", "booking_commissions", "commission_settlements",
  "matches", "match_players", "match_games", "match_results", "player_statistics", "player_rating_history",
  "player_match_profiles", "ai_models", "partner_suggestions",
  "partner_requests", "player_connections", "double_team_suggestions",
  "venue_reviews", "partner_reviews", "reports",
  "notifications", "notification_preferences", "audit_logs"
];

const modules = [
  ["Accounts, Authentication and Authorization", tableOrder.slice(0, 12)],
  ["Venues, Maps and Search", tableOrder.slice(12, 21)],
  ["Booking", tableOrder.slice(21, 24)],
  ["Direct Owner Payment, Refund and Dispute", tableOrder.slice(24, 28)],
  ["Commission and Settlement", tableOrder.slice(28, 31)],
  ["Matches and Player Statistics", tableOrder.slice(31, 37)],
  ["AI Partner Matching and Suggestions", tableOrder.slice(37, 43)],
  ["Reviews and Reports", tableOrder.slice(43, 46)],
  ["Notifications", tableOrder.slice(46, 48)],
  ["System Audit", tableOrder.slice(48, 49)]
];

const descriptions = {
  users: "Stores the common account information of every player, court owner, staff member and administrator.",
  auth_providers: "Stores external login identities, currently including Google OAuth accounts.",
  password_reset_requests: "Stores hashed, expiring password-reset verification requests and attempt information.",
  roles: "Defines application roles such as player, owner, staff and administrator.",
  permissions: "Defines individual system permissions used by role-based access control.",
  role_permissions: "Assigns permissions to roles through a many-to-many relationship.",
  user_roles: "Assigns one or more roles to a user account.",
  player_profiles: "Stores player-specific profile, skill and playing-preference information.",
  court_owner_profiles: "Stores business, verification and bank information for court owners.",
  player_availability_slots: "Stores recurring weekly time ranges when a player is available to play.",
  player_preferred_locations: "Stores player-preferred playing areas and geographic search radii.",
  email_verification_requests: "Stores hashed, one-time email verification challenges for new accounts.",
  venues: "Stores badminton venue information, address, geographic position and review aggregates.",
  courts: "Stores the individual badminton courts belonging to a venue.",
  venue_images: "Stores ordered venue images and identifies the single cover image.",
  services: "Stores the reusable catalog of venue services and amenities.",
  venue_services: "Assigns services and optional service prices to venues.",
  venue_operating_hours: "Stores venue opening and closing times for each day of the week.",
  court_price_rules: "Stores effective court prices by weekday, time range and date range.",
  court_blocks: "Stores court closures caused by maintenance, events or owner actions.",
  favorite_venues: "Stores venues saved as favorites by users.",
  bookings: "Stores booking orders, totals, lifecycle timestamps and current booking status.",
  booking_items: "Stores exact court time slots and prevents concurrent overlapping reservations.",
  booking_status_history: "Stores the immutable history of booking status transitions.",
  payments: "Stores money that a player pays directly to the single court owner by cash or bank transfer.",
  payment_status_history: "Stores the immutable history of every direct-payment status transition.",
  refunds: "Tracks owner-performed refunds and Courtly's confirmation of their outcome.",
  booking_disputes: "Stores booking/payment disputes, responses, evidence JSON and final resolution in one record.",
  platform_fee_configs: "Stores effective commission policies as a percentage or fixed amount.",
  booking_commissions: "Stores the commission debt generated for each completed booking.",
  commission_settlements: "Stores periodic reconciliation and payment of commission debt owed by the owner to Courtly.",
  matches: "Stores badminton matches, optionally associated with a booking and venue.",
  match_players: "Stores match participants, team positions and invitation/join status.",
  match_games: "Stores the score of each game or set within a match.",
  match_results: "Stores the confirmed overall winner of a completed match.",
  player_statistics: "Stores read-optimized aggregate performance statistics and current rating.",
  player_rating_history: "Stores the immutable history of player rating changes.",
  player_match_profiles: "Stores denormalized player feature vectors used for AI partner ranking.",
  ai_models: "Stores versioned CatBoost/baseline model metadata, artifacts, feature schema and evaluation metrics.",
  partner_suggestions: "Stores ranked recommendations, AI confidence, scoring source and explanation data.",
  partner_requests: "Stores partner connection requests and their response status.",
  player_connections: "Stores accepted, blocked or removed directed player connections.",
  double_team_suggestions: "Stores model-generated balanced doubles team suggestions.",
  venue_reviews: "Stores venue ratings and comments, optionally linked to verified bookings.",
  partner_reviews: "Stores ratings and comments that one player gives another after a match.",
  reports: "Stores polymorphic moderation reports for users, venues and reviews.",
  notifications: "Stores in-application notifications and flexible navigation metadata.",
  notification_preferences: "Stores per-user delivery preferences for each notification type.",
  audit_logs: "Stores important administrative, owner and automated system actions."
};

const escapeHtml = (value = "") => String(value)
  .replaceAll("&", "&amp;")
  .replaceAll("<", "&lt;")
  .replaceAll(">", "&gt;");

function splitTopLevel(value) {
  const parts = [];
  let depth = 0;
  let quote = null;
  let start = 0;
  for (let index = 0; index < value.length; index += 1) {
    const char = value[index];
    if (quote) {
      if (char === quote && value[index - 1] !== "\\") quote = null;
      continue;
    }
    if (char === "'" || char === '"') quote = char;
    else if (char === "(") depth += 1;
    else if (char === ")") depth -= 1;
    else if (char === "," && depth === 0) {
      parts.push(value.slice(start, index).trim());
      start = index + 1;
    }
  }
  parts.push(value.slice(start).trim());
  return parts.filter(Boolean);
}

function extractCreateTables(sql) {
  const tables = [];
  const pattern = /CREATE TABLE\s+([a-z_]+)\s*\(/g;
  let match;
  while ((match = pattern.exec(sql))) {
    let depth = 1;
    let quote = null;
    let index = pattern.lastIndex;
    for (; index < sql.length && depth > 0; index += 1) {
      const char = sql[index];
      if (quote) {
        if (char === quote && sql[index - 1] !== "\\") quote = null;
      } else if (char === "'" || char === '"') quote = char;
      else if (char === "(") depth += 1;
      else if (char === ")") depth -= 1;
    }
    tables.push({ name: match[1], body: sql.slice(pattern.lastIndex, index - 1) });
    pattern.lastIndex = index;
  }
  return tables;
}

function parseTable(raw) {
  const items = splitTopLevel(raw.body);
  const columns = [];
  const constraints = [];
  const compositePrimary = new Set();
  const uniqueColumns = new Set();

  for (const item of items) {
    const normalized = item.replace(/\s+/g, " ").trim();
    const pk = normalized.match(/(?:CONSTRAINT\s+\w+\s+)?PRIMARY KEY\s*\(([^)]+)\)/i);
    if (pk) pk[1].split(",").forEach((name) => compositePrimary.add(name.trim()));
    const uq = normalized.match(/(?:CONSTRAINT\s+\w+\s+)?UNIQUE\s*\(([^)]+)\)/i);
    if (uq) {
      const names = uq[1].split(",").map((name) => name.trim());
      if (names.length === 1) uniqueColumns.add(names[0]);
    }
  }

  for (const item of items) {
    const normalized = item.replace(/\s+/g, " ").trim();
    if (/^(CONSTRAINT|PRIMARY KEY|UNIQUE|CHECK|EXCLUDE|FOREIGN KEY)\b/i.test(normalized)) {
      constraints.push(normalized);
      continue;
    }
    const columnMatch = normalized.match(/^([a-z_][a-z0-9_]*)\s+(.+)$/i);
    if (!columnMatch) continue;
    const [, name, remainder] = columnMatch;
    const keyword = /\s+(?=NOT NULL\b|NULL\b|DEFAULT\b|PRIMARY KEY\b|REFERENCES\b|UNIQUE\b|CHECK\b|CONSTRAINT\b)/i.exec(remainder);
    const datatype = (keyword ? remainder.slice(0, keyword.index) : remainder).trim();
    const rules = keyword ? remainder.slice(keyword.index).trim() : "";
    const primary = /PRIMARY KEY/i.test(rules) || compositePrimary.has(name);
    const foreign = /REFERENCES\s+([a-z_]+)\s*\(([^)]+)\)(?:\s+ON DELETE\s+([A-Z ]+))?/i.exec(rules);
    const unique = /\bUNIQUE\b/i.test(rules) || uniqueColumns.has(name);
    const defaultMatch = /DEFAULT\s+((?:'[^']*')|(?:[a-z_]+\([^)]*\))|(?:CURRENT_DATE)|(?:true|false)|(?:-?\d+(?:\.\d+)?))/i.exec(rules);
    const keys = [];
    if (primary) keys.push("PK");
    if (foreign) keys.push("FK");
    if (unique) keys.push("UNIQUE");
    const extra = [];
    if (foreign) extra.push(`References ${foreign[1]}(${foreign[2]})${foreign[3] ? `; ON DELETE ${foreign[3].trim()}` : ""}`);
    if (/\bCHECK\s*\(/i.test(rules)) extra.push("Check constraint");
    columns.push({
      name,
      datatype,
      nullable: primary || /NOT NULL/i.test(rules) ? "Not" : "Yes",
      key: keys.join(" / "),
      defaultValue: defaultMatch ? defaultMatch[1] : "",
      extra: extra.join("; ")
    });
  }

  return { name: raw.name, columns, constraints };
}

const migrationFiles = fs.readdirSync(migrationDir)
  .filter((name) => /^V\d+.*\.sql$/.test(name))
  .sort((a, b) => Number(a.match(/^V(\d+)/)[1]) - Number(b.match(/^V(\d+)/)[1]));
const allSql = migrationFiles.map((name) => fs.readFileSync(path.join(migrationDir, name), "utf8")).join("\n");
const parsed = new Map(extractCreateTables(allSql).map((table) => {
  const result = parseTable(table);
  return [result.name, result];
}));

// V15 changes existing tables with ALTER TABLE statements. Apply those final-state
// changes here so the generated data dictionary matches the migrated database.
function changeTable(name, { rename = {}, drop = [], update = {}, add = [], constraints } = {}) {
  const table = parsed.get(name);
  if (!table) throw new Error(`Cannot update missing table ${name}`);
  table.columns = table.columns
    .filter((column) => !drop.includes(column.name))
    .map((column) => {
      const finalName = rename[column.name] || column.name;
      return { ...column, name: finalName, ...(update[finalName] || {}) };
    });
  table.columns.push(...add);
  if (constraints) table.constraints = constraints;
}

const column = (name, datatype, nullable = "Yes", key = "", defaultValue = "", extra = "") => ({
  name, datatype, nullable, key, defaultValue, extra
});

changeTable("bookings", {
  rename: { expires_at: "payment_expires_at" },
  update: { status: { datatype: "varchar(40)", defaultValue: "'pending_owner_confirmation'" } },
  add: [
    column("price_locked_at", "timestamptz", "Not"),
    column("owner_response_expires_at", "timestamptz"),
    column("owner_responded_at", "timestamptz"),
    column("owner_responded_by", "uuid", "Yes", "FK", "", "References users(id); ON DELETE SET NULL"),
    column("completed_at", "timestamptz"),
    column("rejected_at", "timestamptz"),
    column("rejection_reason", "text")
  ],
  constraints: [
    "CONSTRAINT bookings_status_check CHECK (status IN ('pending_owner_confirmation', 'awaiting_payment', 'confirmed', 'rejected', 'cancelled', 'completed', 'expired', 'disputed', 'refunded'))",
    "CONSTRAINT bookings_amount_check CHECK (total_amount >= 0)"
  ]
});

changeTable("booking_status_history", {
  update: {
    old_status: { datatype: "varchar(40)" },
    new_status: { datatype: "varchar(40)" }
  },
  add: [column("actor_role", "varchar(30)")]
});

changeTable("payments", {
  rename: { transfer_content: "reference_content", paid_at: "confirmed_at" },
  drop: ["provider", "qr_url", "provider_transaction_id"],
  update: { status: { datatype: "varchar(40)", defaultValue: "'awaiting_payment'" } },
  add: [
    column("recipient_owner_id", "uuid", "Not", "FK", "", "References users(id); ON DELETE RESTRICT"),
    column("method", "varchar(30)", "Not"),
    column("bank_name", "varchar(100)"),
    column("bank_account_name", "varchar(150)"),
    column("proof_url", "text"),
    column("payer_reported_at", "timestamptz"),
    column("confirmed_by", "uuid", "Yes", "FK", "", "References users(id); ON DELETE SET NULL"),
    column("rejected_by", "uuid", "Yes", "FK", "", "References users(id); ON DELETE SET NULL"),
    column("rejected_at", "timestamptz"),
    column("rejection_reason", "text")
  ],
  constraints: [
    "CONSTRAINT payments_method_check CHECK (method IN ('cash', 'owner_bank_transfer'))",
    "CONSTRAINT payments_status_check CHECK (status IN ('awaiting_payment', 'payer_reported', 'confirmed', 'rejected', 'expired', 'disputed', 'partially_refunded', 'refunded'))",
    "CONSTRAINT payments_amount_check CHECK (amount >= 0)"
  ]
});

changeTable("platform_fee_configs", {
  add: [column("name", "varchar(150)", "Not")]
});

changeTable("refunds", {
  drop: ["processed_by", "processed_at"],
  update: { status: { datatype: "varchar(40)" } },
  add: [
    column("dispute_id", "uuid", "Yes", "FK", "", "References booking_disputes(id); ON DELETE SET NULL"),
    column("approved_by", "uuid", "Yes", "FK", "", "References users(id); ON DELETE SET NULL"),
    column("owner_reported_at", "timestamptz"),
    column("proof_url", "text"),
    column("confirmed_by", "uuid", "Yes", "FK", "", "References users(id); ON DELETE SET NULL"),
    column("confirmed_at", "timestamptz"),
    column("updated_at", "timestamptz", "Not", "", "now()")
  ],
  constraints: [
    "CONSTRAINT refunds_status_check CHECK (status IN ('requested', 'approved', 'awaiting_owner_refund', 'owner_reported_refunded', 'confirmed', 'rejected', 'failed'))",
    "CONSTRAINT refunds_amount_check CHECK (amount > 0)"
  ]
});

// V16 replaces clustering metadata with versioned AI model metadata.
changeTable("player_match_profiles", {
  drop: ["cluster_label"]
});

parsed.delete("player_clusters");
const aiModels = parsed.get("algorithm_runs");
if (!aiModels) throw new Error("Cannot update missing table algorithm_runs");
parsed.delete("algorithm_runs");
aiModels.name = "ai_models";
parsed.set("ai_models", aiModels);
changeTable("ai_models", {
  rename: {
    algorithm_type: "model_type",
    algorithm_version: "model_version",
    started_at: "training_started_at",
    finished_at: "trained_at"
  },
  update: {
    model_version: { nullable: "Not" },
    status: { defaultValue: "'training'" }
  },
  add: [
    column("artifact_path", "varchar(500)"),
    column("artifact_checksum", "varchar(128)"),
    column("feature_schema_json", "jsonb"),
    column("activated_at", "timestamptz")
  ],
  constraints: [
    "CONSTRAINT aim_type_check CHECK (model_type IN ('catboost_ranker', 'baseline_ranker', 'double_team_ranker'))",
    "CONSTRAINT aim_status_check CHECK (status IN ('training', 'ready', 'active', 'failed', 'archived'))",
    "CONSTRAINT aim_type_version_unique UNIQUE (model_type, model_version)",
    "CONSTRAINT aim_activation_check CHECK (status <> 'active' OR activated_at IS NOT NULL)"
  ]
});

changeTable("partner_suggestions", {
  rename: { run_id: "model_id" },
  update: {
    model_id: { extra: "References ai_models(id); ON DELETE SET NULL" }
  },
  add: [
    column("confidence_score", "numeric(5,4)"),
    column("scoring_source", "varchar(20)", "Not", "", "'baseline'")
  ],
  constraints: [
    "CONSTRAINT psg_status_check CHECK (status IN ('active', 'hidden', 'expired'))",
    "CONSTRAINT psg_self_check CHECK (user_id <> suggested_user_id)",
    "CONSTRAINT psg_unique UNIQUE (user_id, suggested_user_id, created_at)",
    "CONSTRAINT psg_confidence_check CHECK (confidence_score IS NULL OR confidence_score BETWEEN 0 AND 1)",
    "CONSTRAINT psg_source_check CHECK (scoring_source IN ('ai', 'baseline'))",
    "CONSTRAINT psg_model_source_check CHECK (scoring_source <> 'ai' OR model_id IS NOT NULL)"
  ]
});

changeTable("double_team_suggestions", {
  rename: { run_id: "model_id" },
  update: {
    model_id: { extra: "References ai_models(id); ON DELETE CASCADE" }
  }
});

const indexesByTable = new Map();
const droppedIndexes = new Set([
  "bookings_expiring_idx",
  "payments_provider_txn_unique",
  "payments_transfer_content_idx",
  "pmp_cluster_idx",
  "pc_cluster_idx",
  "pc_user_idx",
  "ar_type_started_idx",
  "psg_run_idx",
  "dts_run_idx"
]);
for (const match of allSql.matchAll(/CREATE\s+(UNIQUE\s+)?INDEX\s+([a-z0-9_]+)\s+ON\s+([a-z_]+)\s+([\s\S]*?);/gi)) {
  const [, unique, indexName, tableName, definition] = match;
  if (droppedIndexes.has(indexName)) continue;
  const text = `${unique ? "UNIQUE " : ""}${indexName}: ${definition.replace(/\s+/g, " ").trim()}`;
  indexesByTable.set(tableName, [...(indexesByTable.get(tableName) || []), text]);
}
indexesByTable.set("ai_models", [
  "aim_type_started_idx: (model_type, training_started_at DESC)",
  "UNIQUE aim_one_active_type_idx: (model_type) WHERE status = 'active'"
]);
indexesByTable.set("partner_suggestions", [
  ...(indexesByTable.get("partner_suggestions") || []),
  "psg_model_idx: (model_id)"
]);
indexesByTable.set("double_team_suggestions", [
  ...(indexesByTable.get("double_team_suggestions") || []),
  "dts_model_idx: (model_id)"
]);

const triggersByTable = new Map();
for (const match of allSql.matchAll(/CREATE\s+TRIGGER\s+([a-z0-9_]+)\s+([\s\S]*?)\s+ON\s+([a-z_]+)\s+([\s\S]*?);/gi)) {
  const [, triggerName, timing, tableName, action] = match;
  const text = `${triggerName}: ${timing} ON ${tableName} ${action}`.replace(/\s+/g, " ").trim();
  triggersByTable.set(tableName, [...(triggersByTable.get(tableName) || []), text]);
}

const missing = tableOrder.filter((name) => !parsed.has(name));
if (missing.length || tableOrder.length !== 49) {
  throw new Error(`Expected 49 final tables. Listed ${tableOrder.length}; missing: ${missing.join(", ")}`);
}

const overviewRows = modules.map(([moduleName, tables]) => `
  <tr class="module-row"><td colspan="3">${escapeHtml(moduleName)}</td></tr>
  ${tables.map((name) => `<tr><td class="center">${tableOrder.indexOf(name) + 1}</td><td class="center table-name">${name}</td><td>${escapeHtml(descriptions[name])}</td></tr>`).join("\n")}
`).join("\n");

const detailSections = tableOrder.map((name, index) => {
  const table = parsed.get(name);
  const rows = table.columns.map((column) => `<tr>
    <td>${escapeHtml(column.name)}</td>
    <td class="center">${escapeHtml(column.datatype)}</td>
    <td class="center">${column.nullable}</td>
    <td class="center">${escapeHtml(column.key)}</td>
    <td class="center">${escapeHtml(column.defaultValue)}</td>
    <td>${escapeHtml(column.extra)}</td>
  </tr>`).join("\n");
  const constraints = table.constraints.length
    ? `<p class="constraints"><b>Table constraints:</b> ${table.constraints.map(escapeHtml).join("; ")}</p>`
    : "";
  const indexes = indexesByTable.has(name)
    ? `<p class="constraints"><b>Indexes:</b> ${indexesByTable.get(name).map(escapeHtml).join("; ")}</p>`
    : "";
  const triggers = triggersByTable.has(name)
    ? `<p class="constraints"><b>Triggers:</b> ${triggersByTable.get(name).map(escapeHtml).join("; ")}</p>`
    : "";
  return `<section class="table-detail" id="detail-${name}">
    <h3>2.4.${index + 1}&nbsp;&nbsp;&nbsp;${name}</h3>
    <p class="table-purpose">${escapeHtml(descriptions[name])}</p>
    <table class="detail-table">
      <thead><tr><th>Attributes</th><th>Datatype</th><th>Null</th><th>Key</th><th>Default</th><th>Extra</th></tr></thead>
      <tbody>${rows}</tbody>
    </table>
    ${constraints}${indexes}${triggers}
  </section>`;
}).join("\n");

const relationshipRows = [
  ["users", "auth_providers", "1 - N", "One user can link multiple external providers."],
  ["users", "roles", "N - N", "Resolved through user_roles."],
  ["roles", "permissions", "N - N", "Resolved through role_permissions."],
  ["users", "venues", "1 - N", "A verified owner can manage multiple venues."],
  ["venues", "courts", "1 - N", "A venue contains multiple courts."],
  ["venues", "services", "N - N", "Resolved through venue_services."],
  ["users", "bookings", "1 - N", "A player can create multiple bookings."],
  ["bookings", "booking_items", "1 - N", "A booking contains one or more court slots."],
  ["courts", "booking_items", "1 - N", "A court can be reserved in non-overlapping ranges."],
  ["bookings", "payments", "1 - N", "A booking may have multiple payment attempts."],
  ["payments", "payment_status_history", "1 - N", "Every direct-payment transition is retained for audit."],
  ["bookings", "booking_disputes", "1 - N", "A booking may have disputes with consolidated evidence."],
  ["bookings", "booking_commissions", "1 - 0..1", "A completed booking creates at most one commission debt."],
  ["commission_settlements", "booking_commissions", "1 - N", "A settlement directly groups commission records for one period."],
  ["matches", "match_players", "1 - N", "A match contains participating players."],
  ["matches", "match_games", "1 - N", "A match contains game/set scores."],
  ["matches", "match_results", "1 - 0..1", "A completed match has one final result."],
  ["ai_models", "partner_suggestions", "1 - N", "A model version produces ranked partner suggestions."],
  ["ai_models", "double_team_suggestions", "1 - N", "A model version produces balanced doubles suggestions."],
  ["users", "partner_requests", "N - N self", "Users send requests to other users."],
  ["users", "notifications", "1 - N", "A user receives multiple notifications."]
].map((row) => `<tr>${row.map((cell) => `<td>${escapeHtml(cell)}</td>`).join("")}</tr>`).join("\n");

const html = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Database Design - Courtly</title>
<style>
  @font-face { font-family:"Times New Roman Embedded"; src:url("file:///System/Library/Fonts/Supplemental/Times New Roman.ttf"); }
  @font-face { font-family:"Times New Roman Embedded"; src:url("file:///System/Library/Fonts/Supplemental/Times New Roman Bold.ttf"); font-weight:bold; }
  @page { size:A4; margin:25mm 24mm 20mm 25mm; }
  @page content {
    @top-center { content:"Database Design – Courtly"; font-family:"Times New Roman Embedded"; font-size:11pt; }
    @bottom-right { content:"Page " counter(page) " of " counter(pages); font-family:"Times New Roman Embedded"; font-size:10pt; }
  }
  @page cover { margin:17mm 18mm; counter-reset:page 0; @top-center { content:none; } @bottom-right { content:none; } }
  @page landscape { size:A4 landscape; margin:22mm; @top-center { content:"Database Design – Courtly"; font-family:"Times New Roman Embedded"; font-size:11pt; } @bottom-right { content:"Page " counter(page) " of " counter(pages); font-family:"Times New Roman Embedded"; font-size:10pt; } }
  * { box-sizing:border-box; }
  html,body { margin:0; padding:0; color:#000; font-family:"Times New Roman Embedded", "Times New Roman", serif; font-size:11pt; line-height:1.25; }
  p { margin:0 0 7pt; text-align:justify; }
  h1,h2,h3 { font-weight:normal; page-break-after:avoid; }
  h1 { font-size:14pt; margin:0 0 8pt; }
  h2 { font-size:12pt; margin:6pt 0; }
  h3 { font-size:11pt; margin:8pt 0 5pt 30pt; }
  ul { margin:3pt 0 8pt 24pt; padding-left:14pt; }
  li { margin:2pt 0; text-align:justify; }
  table { width:100%; border-collapse:collapse; margin:6pt 0 10pt; page-break-inside:auto; }
  thead { display:table-header-group; }
  tr { page-break-inside:avoid; }
  th,td { border:.75pt solid #000; padding:5pt 6pt; vertical-align:middle; }
  th { font-weight:normal; background:#e7e7e7; text-align:center; }
  .center { text-align:center; }
  .right { text-align:right; }
  .page { page:content; page-break-before:always; min-height:245mm; }
  .cover { page:cover; page-break-before:auto; height:262mm; border:1.5pt solid #000; padding:8mm 12mm; text-align:center; position:relative; }
  .cover img { width:56mm; margin-top:1mm; }
  .school { color:#4f6f9b; font-size:12pt; margin:2pt 0 24pt; text-align:center; }
  .capstone { font-size:19pt; letter-spacing:.4pt; text-align:center; margin:0 0 4pt; }
  .course { font-size:12pt; text-align:center; margin-bottom:24pt; }
  .document-title { font-size:19pt; text-align:center; margin-bottom:10pt; }
  .project-name { font-size:18pt; text-align:center; margin-bottom:9pt; }
  .project-subtitle { font-size:16pt; line-height:1.45; text-align:center; margin:0 auto 15pt; max-width:135mm; }
  .submitted { text-align:center; line-height:1.45; }
  .cover-signatures { position:absolute; left:18mm; right:18mm; bottom:8mm; text-align:left; }
  .signature-grid { width:100%; border:0; margin:0; }
  .signature-grid td { border:0; padding:4pt 2pt; text-align:center; }
  .section-title { text-align:center; font-size:13pt; margin:5pt 0 8pt; text-transform:uppercase; }
  .header-space { height:10mm; }
  .project-table td:first-child { width:22%; text-align:center; }
  .approval-table td { height:23mm; vertical-align:top; }
  .approval-table td:nth-child(1) { width:38%; }
  .approval-table td:nth-child(2), .approval-table td:nth-child(3) { width:31%; text-align:center; }
  .revision-table { width:92%; margin:10pt auto; }
  .toc a,.figures a { color:#000; text-decoration:none; display:block; }
  .toc a::after,.figures a::after { content:leader('.') target-counter(attr(href), page); }
  .toc .level2 { margin-left:18pt; }
  .toc .level3 { margin-left:36pt; }
  .intro { margin:0 9mm; }
  .overview-table td:nth-child(1) { width:9%; }
  .overview-table td:nth-child(2) { width:29%; }
  .module-row td { font-weight:bold; background:#f0f0f0; text-align:left; }
  .table-name { font-family:"Times New Roman Embedded"; }
  .figure { text-align:center; margin-top:8pt; }
  .figure-caption { text-align:center; margin-top:5pt; }
  .module-diagram { width:100%; height:auto; }
  .relationship-table { font-size:9.5pt; }
  .relationship-table th:nth-child(1),.relationship-table th:nth-child(2) { width:20%; }
  .relationship-table th:nth-child(3) { width:13%; }
  .table-detail { break-inside:auto; margin:0 0 12pt; }
  .table-purpose { margin-left:30pt; font-style:italic; }
  .detail-table { font-size:9pt; table-layout:fixed; }
  .detail-table th:nth-child(1) { width:17%; }
  .detail-table th:nth-child(2) { width:19%; }
  .detail-table th:nth-child(3) { width:8%; }
  .detail-table th:nth-child(4) { width:12%; }
  .detail-table th:nth-child(5) { width:17%; }
  .detail-table th:nth-child(6) { width:27%; }
  .detail-table td { overflow-wrap:anywhere; }
  .constraints { margin:-4pt 0 10pt 30pt; font-size:9pt; }
  .references p { margin-left:18pt; }
</style>
</head>
<body>
  <section class="cover">
    <img src="assets/duy-tan-university-logo.png" alt="Duy Tan University">
    <p class="school">International School</p>
    <p class="capstone">Capstone Project 1</p>
    <p class="course">CMU-SE 450</p>
    <p class="document-title">DATABASE DESIGN DOCUMENT</p>
    <p class="project-name">Courtly</p>
    <p class="project-subtitle">Badminton Court Booking and Player Matching Platform</p>
    <p class="submitted">Submitted by: [Team name]<br>Database Design Review Panel Representative:</p>
    <div class="cover-signatures">
      <table class="signature-grid"><tr><td>Name:</td><td>Signature</td><td>Date</td></tr></table>
      <p style="text-align:center;margin:9pt 0 3pt">Capstone Project 1 - Mentor:</p>
      <table class="signature-grid"><tr><td>Name: [Mentor]</td><td>Signature</td><td>Date</td></tr></table>
    </div>
  </section>

  <section class="page" id="project-information">
    <div class="header-space"></div><h1 class="section-title">Project Information</h1>
    <table class="project-table">
      <tr><td>Project acronym</td><td colspan="3">COURTLY</td></tr>
      <tr><td>Project Title</td><td colspan="3">Courtly - Badminton Court Booking and Player Matching Platform</td></tr>
      <tr><td>Start Date</td><td>[Start date]</td><td class="center">End Date</td><td>[End date]</td></tr>
      <tr><td>Lead Institution</td><td colspan="3">International School, Duy Tan University</td></tr>
      <tr><td>Project Mentor</td><td colspan="3">[Mentor]</td></tr>
      <tr><td>Scrum master<br>/ Project Leader<br>&amp; contact details</td><td colspan="3">[Project leader]<br>Email: [Email]<br>Tel: [Telephone]<br>ID: [Student ID]</td></tr>
      <tr><td>Partner Organization</td><td colspan="3">[Partner organization]</td></tr>
      <tr><td>Project Web URL</td><td colspan="3">[Project URL]</td></tr>
      <tr><td>Team members</td><td class="center">Name</td><td class="center">Email</td><td class="center">Tel</td></tr>
      <tr><td>[Student ID]</td><td>[Member 1]</td><td>[Email]</td><td>[Telephone]</td></tr>
      <tr><td>[Student ID]</td><td>[Member 2]</td><td>[Email]</td><td>[Telephone]</td></tr>
      <tr><td>[Student ID]</td><td>[Member 3]</td><td>[Email]</td><td>[Telephone]</td></tr>
      <tr><td>[Student ID]</td><td>[Member 4]</td><td>[Email]</td><td>[Telephone]</td></tr>
      <tr><td>[Student ID]</td><td>[Member 5]</td><td>[Email]</td><td>[Telephone]</td></tr>
    </table>
  </section>

  <section class="page" id="document-approvals">
    <div class="header-space"></div><h1 class="section-title">Document Approvals</h1>
    <p class="center">The following signatures are required for approval of this document.</p>
    <table class="approval-table">
      ${[1,2,3,4,5].map((number) => `<tr><td>[Member ${number}]<br>Student ID: [Student ID]<br>${number === 1 ? "Team Leader" : "Team Member"}</td><td>Signature</td><td>Date</td></tr>`).join("")}
    </table>
  </section>

  <section class="page" id="revision-history">
    <div class="header-space"></div><h1 class="section-title">Revision History</h1>
    <table class="revision-table"><thead><tr><th>Version</th><th>Date</th><th>Comments</th><th>Author</th><th>Approval</th></tr></thead>
      <tbody>
        <tr><td class="center">1.0</td><td class="center">12/10/2026</td><td class="center">Create Courtly Database Design</td><td class="center">All members</td><td></td></tr>
        <tr><td class="center">1.1</td><td class="center">15/10/2026</td><td class="center">Update direct owner payment, disputes, commissions and settlements</td><td class="center">All members</td><td></td></tr>
        <tr><td class="center">1.2</td><td class="center">27/10/2026</td><td class="center">Replace player clustering with versioned CatBoost AI partner ranking</td><td class="center">All members</td><td></td></tr>
      </tbody>
    </table>
  </section>

  <section class="page toc" id="table-of-content">
    <div class="header-space"></div><h1 class="section-title">Table of Content</h1>
    <p><a href="#introduction">1. Introduction</a></p>
    <p class="level2"><a href="#purpose">1.1. Purpose</a></p>
    <p class="level2"><a href="#scope">1.2. Scope</a></p>
    <p class="level2"><a href="#postgresql">1.3. Introduction about PostgreSQL and PostGIS</a></p>
    <p><a href="#database-design">2. Database Design</a></p>
    <p class="level2"><a href="#table-overview">2.1. Table Overview</a></p>
    <p class="level2"><a href="#entity-relationship-diagram">2.2. Entity Relationship Diagram</a></p>
    <p class="level2"><a href="#table-relationship-diagram">2.3. Table Relationship Diagram</a></p>
    <p class="level2"><a href="#detail">2.4. Detail</a></p>
    ${tableOrder.map((name, index) => `<p class="level3"><a href="#detail-${name}">2.4.${index + 1}. ${name}</a></p>`).join("")}
    <p><a href="#references">3. References</a></p>
  </section>

  <section class="page figures" id="figure-list">
    <div class="header-space"></div><h1 class="section-title" style="text-transform:none">Figure</h1>
    <p><a href="#figure-1">Figure 1. Courtly Entity Relationship Diagram</a></p>
    <p><a href="#figure-2">Figure 2. Courtly Table Relationship Diagram</a></p>
  </section>

  <section class="page intro" id="introduction">
    <div class="header-space"></div><h1>1.&nbsp;&nbsp;&nbsp;Introduction</h1>
    <ul><li>The Database Design maps Courtly's logical data model to PostgreSQL and PostGIS while considering transactional integrity, security, search performance, booking concurrency and player-matching requirements.</li></ul>
    <h2 id="purpose">1.1. Purpose</h2>
    <ul><li>The purpose of this Database Design is to provide an implementable and reviewable specification for every database object used by Courtly. The document is aligned with the actual Flyway migrations and supports development, testing, deployment and maintenance.</li></ul>
    <h2 id="scope">1.2. Scope</h2>
    <ul>
      <li>To describe the relational design for accounts, venues, bookings, direct owner payments, refunds, disputes, commission reconciliation, matches, player statistics, partner matching, reviews, notifications and audit history.</li>
      <li>To specify primary keys, foreign keys, nullability, defaults, checks, unique rules, exclusion constraints and performance indexes.</li>
      <li>To serve as the baseline for application entities. Flyway manages the schema and Hibernate uses <i>ddl-auto=validate</i>.</li>
    </ul>
    <h2 id="postgresql">1.3. Introduction about PostgreSQL and PostGIS</h2>
    <ul>
      <li>PostgreSQL is an open-source relational database management system with strong transaction support, rich constraints, partial indexes, JSONB and extensibility.</li>
      <li>PostGIS adds geographic types and spatial indexes. Courtly uses <i>geography(Point, 4326)</i> and GiST indexes for nearby venue and player-location searches.</li>
      <li>The schema uses UUID primary keys, <i>timestamptz</i> for absolute time, exact numeric types for money and JSONB only for flexible metadata, model schemas, metrics or explanation output.</li>
      <li>The extensions <i>pgcrypto</i>, <i>citext</i>, <i>btree_gist</i>, <i>postgis</i>, <i>pg_trgm</i> and <i>unaccent</i> support UUIDs, booking conflict prevention and Vietnamese accent-insensitive search.</li>
    </ul>
  </section>

  <section class="page" id="database-design">
    <div class="header-space"></div><h1>2.&nbsp;&nbsp;&nbsp;Database Design</h1>
    <h2 id="table-overview">2.1.&nbsp;&nbsp;&nbsp;Table Overview</h2>
    <table class="overview-table"><thead><tr><th>No.</th><th>Table name</th><th>Short Description</th></tr></thead><tbody>${overviewRows}</tbody></table>
  </section>

  <section class="page" id="entity-relationship-diagram">
    <div class="header-space"></div><h2>2.2.&nbsp;&nbsp;&nbsp;Entity Relationship Diagram</h2>
    <div class="figure" id="figure-1">
      <svg class="module-diagram" viewBox="0 0 760 650" xmlns="http://www.w3.org/2000/svg">
        <defs><marker id="arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto"><path d="M0,0 L8,4 L0,8 z" fill="#555"/></marker></defs>
        <style>.b{fill:#e6eef5;stroke:#466b8e;stroke-width:1.5}.t{font:16px 'Times New Roman';text-anchor:middle}.s{font:12px 'Times New Roman';text-anchor:middle}.l{stroke:#555;stroke-width:1.4;marker-end:url(#arrow)}</style>
        <rect class="b" x="280" y="25" width="200" height="62"/><text class="t" x="380" y="52">Users and RBAC</text><text class="s" x="380" y="73">12 tables</text>
        <rect class="b" x="40" y="145" width="200" height="62"/><text class="t" x="140" y="172">Venues and Courts</text><text class="s" x="140" y="193">9 tables</text>
        <rect class="b" x="280" y="145" width="200" height="62"/><text class="t" x="380" y="172">Bookings</text><text class="s" x="380" y="193">3 tables</text>
        <rect class="b" x="520" y="145" width="200" height="62"/><text class="t" x="620" y="172">Payment and Dispute</text><text class="s" x="620" y="193">4 tables</text>
        <rect class="b" x="520" y="285" width="200" height="62"/><text class="t" x="620" y="312">Commission Settlement</text><text class="s" x="620" y="333">3 tables</text>
        <rect class="b" x="40" y="285" width="200" height="62"/><text class="t" x="140" y="312">Matches and Statistics</text><text class="s" x="140" y="333">6 tables</text>
        <rect class="b" x="40" y="425" width="200" height="62"/><text class="t" x="140" y="452">AI Partner Matching</text><text class="s" x="140" y="473">6 tables</text>
        <rect class="b" x="280" y="425" width="200" height="62"/><text class="t" x="380" y="452">Reviews and Reports</text><text class="s" x="380" y="473">3 tables</text>
        <rect class="b" x="520" y="425" width="200" height="62"/><text class="t" x="620" y="452">Notifications</text><text class="s" x="620" y="473">2 tables</text>
        <rect class="b" x="280" y="565" width="200" height="62"/><text class="t" x="380" y="592">Audit Logs</text><text class="s" x="380" y="613">1 table</text>
        <path class="l" d="M330 87 L205 145"/><path class="l" d="M380 87 L380 145"/><path class="l" d="M430 87 L555 145"/>
        <path class="l" d="M240 176 L280 176"/><path class="l" d="M480 176 L520 176"/><path class="l" d="M620 207 L620 285"/>
        <path class="l" d="M330 207 L205 285"/><path class="l" d="M140 347 L140 425"/><path class="l" d="M240 316 L340 425"/>
        <path class="l" d="M480 456 L520 456"/><path class="l" d="M380 487 L380 565"/>
      </svg>
      <p class="figure-caption">Figure 1. Courtly Entity Relationship Diagram</p>
    </div>
  </section>

  <section class="page" id="table-relationship-diagram">
    <div class="header-space"></div><h2>2.3.&nbsp;&nbsp;&nbsp;Table Relationship Diagram</h2>
    <div id="figure-2">
      <table class="relationship-table"><thead><tr><th>Parent table</th><th>Related table</th><th>Cardinality</th><th>Relationship description</th></tr></thead><tbody>${relationshipRows}</tbody></table>
      <p class="figure-caption">Figure 2. Courtly Table Relationship Diagram</p>
    </div>
  </section>

  <section class="page" id="detail">
    <div class="header-space"></div><h2>2.4.&nbsp;&nbsp;&nbsp;Detail</h2>
    ${detailSections}
  </section>

  <section class="page references" id="references">
    <div class="header-space"></div><h1>3.&nbsp;&nbsp;&nbsp;References</h1>
    <p>[1] Courtly Flyway migrations: backend/src/main/resources/db/migration/V1-V16.</p>
    <p>[2] PostgreSQL Documentation: https://www.postgresql.org/docs/</p>
    <p>[3] PostGIS Documentation: https://postgis.net/documentation/</p>
    <p>[4] Flyway Documentation: https://documentation.red-gate.com/flyway</p>
    <p>[5] Courtly Function Specification and Database Design Notes, version 27/10/2026.</p>
  </section>
</body>
</html>`;

fs.writeFileSync(outputPath, html);
console.log(`Generated ${path.relative(root, outputPath)} with ${tableOrder.length} final business tables.`);
