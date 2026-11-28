# AI Integration

## Purpose
AI provider configuration, tool detection, delivery method routing, and credential management.

## Requirements

### Requirement: AI providers

The plugin SHALL support Claude, OpenAI and Gemini as Direct API providers, storing credentials in IntelliJ PasswordSafe. API keys SHALL be sent in provider-specific headers (`Authorization: Bearer` for Claude and OpenAI, `x-goog-api-key` for Gemini) and SHALL NOT appear in request URLs or query strings. Each provider SHALL be called with a valid, current API contract, and each response parser SHALL be contract-tested against captured provider responses.

#### Scenario: API generation
- **WHEN** a user configures a Direct API provider with a valid key
- **THEN** the plugin SHALL generate artifacts by calling the provider's API directly

#### Scenario: Test connection
- **WHEN** the user clicks "Test Connection"
- **THEN** the plugin SHALL verify the key by requesting the provider's model list, a read-only call with no generation or token cost. It SHALL then either show success and populate the model selector from the returned list, or show a provider-specific error message. For Claude, the request SHALL use the Workspace ID currently entered in the settings form; for OpenAI, the Organization ID and Project ID currently entered.

#### Scenario: Gemini auth header
- **WHEN** the plugin builds a Gemini API request
- **THEN** the API key SHALL be set as the `x-goog-api-key` request header AND the request URL SHALL NOT contain a `?key=` query parameter (or any other form of the key)

#### Scenario: Claude auth header
- **WHEN** the plugin builds a Claude API request (list-models or generation)
- **THEN** the API key SHALL be sent as `Authorization: Bearer <key>`, the legacy `x-api-key` header SHALL NOT be sent, and the request URL SHALL NOT contain the key

#### Scenario: Claude workspace header when configured
- **WHEN** a Claude Workspace ID is configured and the plugin builds a Claude list-models or generation request
- **THEN** the request SHALL carry `anthropic-workspace-id` with that value

#### Scenario: Claude workspace header omitted when blank
- **WHEN** no Claude Workspace ID is configured
- **THEN** Claude requests SHALL NOT carry an `anthropic-workspace-id` header, so keys scoped to a single workspace keep working unchanged

#### Scenario: Workspace ID validation
- **WHEN** the user enters a Workspace ID that does not start with `wrkspc_`
- **THEN** the settings form SHALL flag the value as invalid and SHALL NOT send it

#### Scenario: OpenAI organization and project headers when configured
- **WHEN** an OpenAI Organization ID and Project ID are configured and the plugin builds an OpenAI list-models or generation request
- **THEN** the request SHALL carry `OpenAI-Organization` and `OpenAI-Project` with those values

#### Scenario: OpenAI headers omitted when blank
- **WHEN** neither OpenAI field is configured
- **THEN** OpenAI requests SHALL carry neither `OpenAI-Organization` nor `OpenAI-Project`, so they are byte-identical in their headers to requests before these settings existed

#### Scenario: Only the configured OpenAI header is sent
- **WHEN** only the Project ID is configured
- **THEN** OpenAI requests SHALL carry `OpenAI-Project` and SHALL NOT carry `OpenAI-Organization`

#### Scenario: Unexpected OpenAI ID prefix
- **WHEN** the user enters an Organization ID that does not start with `org-`, or a Project ID that does not start with `proj_`
- **THEN** the settings form SHALL show a warning for that field, and the value SHALL still be saved and sent as entered (trimmed)

#### Scenario: OpenAI settings only for OpenAI
- **WHEN** the selected provider is Claude or Gemini
- **THEN** the Organization ID and Project ID fields SHALL be hidden, and requests to that provider SHALL carry neither OpenAI header

#### Scenario: Valid provider defaults
- **WHEN** a user selects a provider without choosing an explicit model, and live discovery is unavailable
- **THEN** the fallback default model SHALL be a valid current model identifier (for Claude, a dateless alias with no fabricated release-date suffix) so the first API call does not fail with a model-not-found error

#### Scenario: Anthropic version header
- **WHEN** the plugin builds a Claude API request
- **THEN** the request SHALL carry `anthropic-version: 2026-10-21`

#### Scenario: OpenAI reasoning-model token parameter
- **WHEN** the plugin builds an OpenAI request for a reasoning-family model (for example `o1`, `o4-mini`, `gpt-5`, `gpt-6-luna`)
- **THEN** the request SHALL send `max_completion_tokens` rather than `max_tokens`; for the legacy chat families (for example `gpt-4o`, `gpt-3.5-turbo`) the request SHALL send `max_tokens`

#### Scenario: Response parser contract
- **WHEN** a provider returns its response shape
- **THEN** the plugin SHALL extract the generated text from that shape. A contract test SHALL verify this by driving each provider's parser from a captured provider response, live-captured for Claude.

#### Scenario: Claude response with a leading thinking block
- **WHEN** a Claude response's content starts with a `thinking` or `redacted_thinking` block followed by one or more `text` blocks
- **THEN** the plugin SHALL return the concatenated text of the `text` blocks and SHALL NOT fail

#### Scenario: Claude response with no text block
- **WHEN** a Claude response contains no `text` block (for example, the token limit was reached while thinking)
- **THEN** the plugin SHALL report a clear error that names the response's `stop_reason`, and SHALL NOT fail with an unhandled exception

#### Scenario: Gemini response with several parts
- **WHEN** a Gemini candidate's content has several parts, some marked `thought: true`
- **THEN** the plugin SHALL return the concatenated text of the parts that are not thoughts

#### Scenario: Response with no usable text
- **WHEN** a Gemini candidate has no content or no text parts, or an OpenAI choice's `content` is null or empty
- **THEN** the plugin SHALL report an error naming the reason the provider gives (Gemini `finishReason` or `promptFeedback.blockReason`; OpenAI `refusal` or `finish_reason`), and SHALL NOT write an empty artifact

#### Scenario: Fallback lists contain no retired models
- **WHEN** the static fallback lists are checked against the providers' published deprecation pages
- **THEN** no listed model SHALL be retired, and no default SHALL be a deprecated model when a non-deprecated replacement is published

#### Scenario: Claude Workspace ID
- **WHEN** Claude is the selected provider
- **THEN** the Workspace ID setting SHALL be shown, validated as a `wrkspc_` identifier
- **AND** when set, every Claude request (list-models and generation) SHALL carry it as `anthropic-workspace-id`; when empty, the header SHALL be omitted
- **AND** it SHALL be a regular setting, never in PasswordSafe, and never written to an OpenSpec project file

#### Scenario: OpenAI Organization and Project IDs
- **WHEN** OpenAI is the selected provider
- **THEN** the optional Organization ID and Project ID settings SHALL be shown
- **AND** when set, each request SHALL carry it as `OpenAI-Organization` or `OpenAI-Project`; a blank field SHALL send no header
- **AND** a value without the prefix (`org-`, `proj_`) SHALL be flagged with a warning but still saved and sent
- **AND** the help text SHALL say the IDs are needed only for legacy user API keys or for users in more than one organization, and where to find each ID, without describing project or service-account behaviour
- **AND** they SHALL be regular settings, never in PasswordSafe, and never in project files

#### Scenario: Current API contract
- **WHEN** a provider default is chosen
- **THEN** it SHALL be a valid current model identifier; Claude defaults SHALL be dateless aliases
- **AND** Anthropic requests SHALL send `anthropic-version: 2026-10-21`
- **AND** OpenAI requests SHALL send `max_tokens` only to the legacy non-reasoning families (`gpt-3.5`, `gpt-4`, including `gpt-4o` and `gpt-4.1`, and `chatgpt-4o`), and `max_completion_tokens` to every other model, including the reasoning families and later ones; a fine-tuned model SHALL follow its base model

#### Scenario: Response parsing
- **WHEN** a Claude response is parsed
- **THEN** it SHALL return the concatenated text of every `text` block, skipping `thinking` and `redacted_thinking` blocks
- **WHEN** a Gemini response is parsed
- **THEN** it SHALL return the concatenated text of every part not marked as a thought
- **AND** a response with no usable text SHALL be an error naming the provider's stop, finish, refusal or block reason, and SHALL NOT yield empty text as an artifact
- **AND** when no live model list is available, the selector SHALL fall back to the static default list

### Requirement: Dynamic model discovery

When a provider key is configured, the plugin SHALL populate the model selector from the provider's live model list, fetched with the configured key off the EDT. The selector SHALL remain editable. Without a key, offline, or on a failed fetch, the plugin SHALL fall back to the static defaults rather than an empty selector. Each list-models parser SHALL be contract-tested against a captured provider response.

#### Scenario: Populate from the account's live model list
- **WHEN** a valid key is present and the model list is requested (via Test or a refresh)
- **THEN** the plugin SHALL fetch the provider's model list with that key and populate the model selector with the returned models

#### Scenario: Filter to generation-capable models
- **WHEN** the provider reports per-model generation capabilities (e.g. Gemini's `supportedGenerationMethods`)
- **THEN** the populated list SHALL include only models that support the generation method the plugin uses

#### Scenario: Fallback when discovery is unavailable
- **WHEN** no key is configured, the plugin is offline, or the list-models fetch fails
- **THEN** the model selector SHALL fall back to the static default list and SHALL NOT be left empty

#### Scenario: Discovery fetch runs off the EDT
- **WHEN** the plugin fetches the provider's model list
- **THEN** the network call SHALL run on a background thread and the selector update SHALL be posted back to the EDT

#### Scenario: Manual override preserved
- **WHEN** a user types a model identifier not present in the fetched list
- **THEN** the plugin SHALL use the entered value (the selector remains editable)

#### Scenario: Default selection prefers the static default
- **WHEN** no model is chosen yet and the fetched list contains the provider's static default model
- **THEN** the selector SHALL select that default rather than the list's first entry, which may be an access-limited or non-chat model

#### Scenario: Filtering and default selection
- **WHEN** a provider marks generation capability per model (Gemini's `supportedGenerationMethods`)
- **THEN** the list SHALL be filtered to models supporting the generation method the plugin uses
- **AND** when no model is chosen, the selection SHALL be the static default if the fetched list contains it, and the first fetched model otherwise

### Requirement: Operation-time model selection

The AI model SHALL be selectable at operation time from the OpenSpec tool window, alongside the delivery-mode selector. The selector SHALL be editable, populated from the live list with the static defaults as fallback, and shown and enabled only when the delivery mode is Direct API. Choosing a model SHALL persist to the model setting and be used by later Direct API operations, without a modal prompt.

#### Scenario: Model is selectable in the tool window
- **WHEN** Direct API is the active delivery mode and a provider key is configured
- **THEN** the tool window SHALL show an editable model selector populated from the account's live model list (falling back to the static default list), and its selection SHALL determine the model used by subsequent Direct API operations

#### Scenario: Selection persists and drives operations without a mid-flow prompt
- **WHEN** the user picks or types a model in the tool-window selector and then triggers a generation (chip generate, Fast-Forward, Continue, or Explore)
- **THEN** the selection SHALL be persisted to the configured model and the operation SHALL use it directly, without prompting the user to choose a model during the operation

#### Scenario: Selector is Direct-API-only
- **WHEN** the active delivery mode is Clipboard or Editor Tab
- **THEN** the tool-window model selector SHALL be hidden or disabled, since no model is used for those delivery modes

#### Scenario: Model fetch runs off the EDT
- **WHEN** the tool-window selector fetches the live model list to populate itself
- **THEN** the network call SHALL run on a background thread and the selector update SHALL be posted back to the EDT

#### Scenario: Direct API surfaces when configured mid-session
- **WHEN** the tool window is already open with no Direct API provider configured, and the user then configures a provider (Settings → Apply, or finishing the Setup Wizard)
- **THEN** the tool window SHALL add the Direct API delivery option — making the model selector available once Direct API is the active delivery mode — without an IDE restart, and SHALL preserve the user's current delivery-method selection

#### Scenario: Runtime configuration
- **WHEN** a provider is configured at runtime (after Settings is applied, or the Setup Wizard finishes)
- **THEN** the Direct API delivery option and this selector SHALL be available without restarting the IDE or reopening the project
- **AND** the selected delivery method SHALL NOT change

#### Scenario: Off-EDT live fetch
- **WHEN** the selector triggers a live model fetch
- **THEN** the fetch SHALL run off the EDT

### Requirement: Delivery method routing

The plugin SHALL support three delivery methods (clipboard, editor tab, Direct API) with smart default selection based on detected tools and configured providers. When the delivery method is Direct API, its configuration state SHALL gate Fast-Forward, whose Direct API run needs a provider; with clipboard or editor tab, Fast-Forward hands off to the AI tool and needs none.

#### Scenario: Resolution chain
- **WHEN** determining the delivery method
- **THEN** the plugin SHALL check: user preference → configured API → detected tools → generic clipboard fallback

#### Scenario: Direct API gates FF availability
- **WHEN** the delivery method is Direct API and Direct API is not configured (no provider selected or no API key)
- **THEN** the FF action SHALL be unavailable

#### Scenario: Fast-Forward in a handoff needs no provider
- **WHEN** the delivery method is Clipboard or Editor Tab
- **THEN** the FF action SHALL be available whether or not Direct API is configured

### Requirement: Tool-specific guidance

The plugin SHALL provide tool-specific delivery guidance (chat panel name, paste instructions, slash command prefix) for each detected AI tool. Tools classified as `IDE_PANEL` SHALL receive panel-specific copy ("Open <Panel> and paste the prompt"); tools classified as `CLI` SHALL receive terminal-paste copy ("Paste into <Tool>"). Tools without an explicit `TOOL_GUIDANCE` entry SHALL fall back to a generic default.

#### Scenario: Post-delivery guidance
- **WHEN** the user generates via clipboard or editor for an IDE panel tool
- **THEN** the plugin SHALL display tool-specific instructions (e.g., "Open Copilot Chat and paste the prompt")

#### Scenario: Terminal CLI tool guidance
- **WHEN** the user generates via clipboard or editor for a tool classified as `CLI` that has an explicit `TOOL_GUIDANCE` entry (e.g., Claude Code, Gemini, Codex, OpenCode, ForgeCode, Bob Shell)
- **THEN** the plugin SHALL display "Paste into <Tool>" copy and identify the chat-panel name as "terminal"

#### Scenario: ForgeCode and Bob Shell explicit guidance
- **WHEN** the user generates for ForgeCode or Bob Shell
- **THEN** the lookup SHALL return a `ToolGuidance` with `chatPanelName == "terminal"` and `pasteAction == "Paste into ForgeCode"` or `"Paste into Bob Shell"` respectively, NOT the `DEFAULT_GUIDANCE` placeholder

#### Scenario: Junie explicit guidance with slash-command prefix
- **WHEN** the user generates for Junie
- **THEN** the lookup SHALL return a `ToolGuidance` with `chatPanelName == "Junie"`, `pasteAction == "Open Junie and paste the prompt"`, and `promptPrefix == "/opsx-"` matching JetBrains' documented slash-command convention

#### Scenario: Lingma explicit guidance without slash prefix
- **WHEN** the user generates for Lingma
- **THEN** the lookup SHALL return a `ToolGuidance` with `chatPanelName == "Lingma chat"`, `pasteAction == "Open Lingma chat and paste the prompt"`, and `promptPrefix == null` (file-based slash-command discovery is not confirmed by Alibaba's Lingma documentation, so the prompt is delivered verbatim)

#### Scenario: Default fallback when no explicit entry exists
- **WHEN** the user generates for a tool with no `TOOL_GUIDANCE` entry (e.g., any future tool not yet wired up)
- **THEN** the plugin SHALL return `DEFAULT_GUIDANCE` ("your AI tool" / "Paste into your AI tool") rather than throwing or returning null

### Requirement: Settings panel

The plugin SHALL organize settings into distinct sections: CLI detection, general options, delivery preferences, and Direct API configuration with provider/model selection.

#### Scenario: Settings layout
- **WHEN** the user opens Settings → Tools → OpenSpec
- **THEN** they SHALL see organized sections with CLI status, delivery dropdown, and API configuration

### Requirement: Claude workspace errors

When the Claude API rejects a request because of workspace selection, the plugin SHALL show an actionable message instead of the raw provider error. This applies to both Test and generation.

#### Scenario: Key not scoped to a workspace
- **WHEN** Claude returns HTTP 400 stating that the key is not scoped to a workspace and the request must include `anthropic-workspace-id`
- **THEN** the plugin SHALL tell the user to enter a Workspace ID in the Direct API settings or to use an API key scoped to one workspace

#### Scenario: Workspace ID not recognized
- **WHEN** Claude returns HTTP 400 stating that the `anthropic-workspace-id` header must be a valid workspace ID
- **THEN** the plugin SHALL tell the user that Claude doesn't recognize the configured Workspace ID and where to copy it from, and SHALL NOT report the key as unscoped

#### Scenario: Workspace not found
- **WHEN** Claude returns HTTP 404 stating that the requested workspace was not found
- **THEN** the plugin SHALL tell the user that the configured Workspace ID wasn't found or isn't accessible with this key

### Requirement: Direct API multi-file artifacts

When an artifact's output path is a glob (for example `specs/**/*.md`), Direct API generation SHALL produce one file per marked section of the response instead of writing the glob as a file name. The prompt SHALL state the marker format and supply the context an API call can't look up: existing capability paths, the main specs the proposal names, and the change's existing files for that artifact.

#### Scenario: Specs generated over Direct API
- **WHEN** the user generates the `specs` artifact through Direct API and the response marks one or more files whose paths match the artifact's glob
- **THEN** the plugin SHALL write each marked file at its path inside the change, creating directories as needed, and report the files it wrote

#### Scenario: Prompt supplies what the model can't look up
- **WHEN** the plugin builds a Direct API prompt for an artifact with a glob output path
- **THEN** the prompt SHALL include the file-marker format, the capability paths under `openspec/specs/`, the full text of each main spec whose capability path the proposal names, and the artifact's files that already exist in the change

#### Scenario: Invalid file path in the response
- **WHEN** any marked path is absolute, contains `..`, or does not match the artifact's glob
- **THEN** the plugin SHALL write none of the files and SHALL report which path was rejected

#### Scenario: Response with no marked files
- **WHEN** the response contains no file markers
- **THEN** the plugin SHALL write nothing and SHALL report that the response named no files

#### Scenario: Same writer for every Direct API path
- **WHEN** an artifact is generated through Direct API from the tool window or through Generate All / Fast-Forward
- **THEN** both SHALL write the result through the same writer, so a glob output path is handled identically

### Requirement: Settings reachable from the OpenSpec menu

The plugin SHALL offer a "Settings…" action in the OpenSpec menu and on the tool window toolbar that opens the plugin's settings page.

#### Scenario: Settings from the menu
- **WHEN** the user chooses OpenSpec → Settings…
- **THEN** the OpenSpec settings page SHALL open

#### Scenario: Settings on the toolbar
- **WHEN** the tool window toolbar is shown
- **THEN** it SHALL include the Settings action, with an icon different from Manage AI Tools'

### Requirement: Agent tools and Direct API are told apart and linked

The plugin SHALL name AI coding agents (Manage AI Tools) and Direct API providers so that each says what it does, and each surface SHALL point to the other.

#### Scenario: The API delivery label names the API
- **WHEN** a Direct API provider is configured and no delivery preference is saved
- **THEN** the delivery label SHALL read "Generate via <provider> API", for example "Generate via Claude API"

#### Scenario: Adding a tool says what it did
- **WHEN** the user adds or configures a tool in Manage AI Tools and OpenSpec succeeds
- **THEN** the plugin SHALL say the tool is set up, that OpenSpec wrote its skills (CLI 2.x) or its `/opsx` commands (CLI 1.x) to the project, and that prompts are labeled "Copy for <tool>" to paste into the agent

#### Scenario: The CLI's setup note is passed on
- **WHEN** that notification is for a tool whose registry entry in the detected CLI release has a setup note (Hermes from 1.7, with its 2.x text from 2.0, and on 2.1 nine existing tools that use the universal skills folder)
- **THEN** the notification SHALL include the setup note exactly as the CLI printed it in that run ("Setup required for <tool>: <note>"), and none when it printed none
- **AND** a plain `init` that stays in the project, because the project already has skills of its own or a saved scope says project, SHALL pass Hermes's note on, as the CLI prints it there

#### Scenario: The dialog's subtitle names what OpenSpec writes
- **WHEN** Manage AI Tools opens
- **THEN** its subtitle SHALL describe the agents as running OpenSpec's skills on CLI 2.x and its `/opsx` commands on CLI 1.x

#### Scenario: Adding a tool offers Direct API
- **WHEN** that notification is shown and no Direct API provider is configured
- **THEN** it SHALL offer "Set up Direct API…", which opens the settings page

#### Scenario: Direct API points to agents
- **WHEN** the user views the Direct API section of the settings page
- **THEN** it SHALL say Direct API is optional, that an agent like Claude Code needs no key, and SHALL link to Manage AI Tools

### Requirement: Review before Direct API Regenerate writes

When Regenerate runs through Direct API, the plugin SHALL show the generated result against the current files before writing anything, and SHALL write only when the user accepts. The review SHALL cover every file the result would write. With a note, the prompt SHALL include the artifact's current content so the model revises it rather than starting over.

#### Scenario: Accept writes the result
- **WHEN** Direct API returns a regenerated `design.md` and the user accepts the review
- **THEN** the plugin SHALL write `design.md` and report that it was regenerated

#### Scenario: Reject writes nothing
- **WHEN** the user rejects the review, or closes it without accepting
- **THEN** the plugin SHALL write no file, the artifact's files SHALL stay byte-identical, and the plugin SHALL report that the regeneration was discarded

#### Scenario: A multi-file artifact is reviewed as one
- **WHEN** Direct API regenerates `specs` and the result has files for `auth` and `billing`, where `billing` has no file yet
- **THEN** the review SHALL show both files, `billing` against an empty side, and accepting SHALL write both while rejecting SHALL write neither

#### Scenario: A file changed during the review
- **WHEN** a file the review shows is changed, in the editor or on disk, before the user accepts
- **THEN** the plugin SHALL write no file and SHALL report that the file changed since the review, so edits the user did not see are never overwritten

#### Scenario: Accepting can be undone
- **WHEN** the user accepts the review
- **THEN** the write SHALL be one undoable action named after the artifact

#### Scenario: A rejected response is not reviewed
- **WHEN** the result would be refused by the multi-file rules (an invalid path, or no marked files)
- **THEN** the plugin SHALL report the refusal as it does today and SHALL NOT open a review

#### Scenario: The current content goes with a note
- **WHEN** the user regenerates a single-file artifact over Direct API with a note
- **THEN** the prompt SHALL include the artifact's current content, marked as the version to revise

#### Scenario: Only Regenerate is reviewed
- **WHEN** an artifact is generated over Direct API from a READY chip, Generate All Remaining or Fast-Forward
- **THEN** the plugin SHALL write the result without a review, as today

### Requirement: OpenAI organization and project errors

When OpenAI rejects a request as unauthenticated (HTTP 401) and an Organization ID or Project ID is configured, the plugin SHALL keep OpenAI's own error message and SHALL suggest checking that the configured IDs belong to this API key, in addition to checking the key. This applies to both Test and generation. The plugin SHALL NOT infer the cause from the error body.

#### Scenario: 401 with an OpenAI ID configured
- **WHEN** OpenAI returns HTTP 401 and an Organization ID or a Project ID is configured
- **THEN** the error SHALL show OpenAI's message and a suggestion to check the API key and that the Organization and Project IDs in the Direct API settings belong to it

#### Scenario: 401 with no OpenAI ID configured
- **WHEN** OpenAI returns HTTP 401 and neither field is configured
- **THEN** the error SHALL be reported as it is today, suggesting only to check the API key

### Requirement: Direct API error classification

When a Direct API request fails, the plugin SHALL choose its suggestion from the provider's documented error field in the body, and SHALL fall back to the HTTP status only when the body has no recognized field. The provider's own error message SHALL be kept. This applies to Test and every generation path.

#### Scenario: Body field decides over status
- **WHEN** a provider returns HTTP 429 with a body whose code names a quota or spend limit
- **THEN** the plugin SHALL give the quota or spend-limit suggestion, not the rate-limit one

#### Scenario: Body that isn't JSON
- **WHEN** a provider returns an error whose body is not JSON or has no recognized field
- **THEN** the plugin SHALL choose the suggestion from the HTTP status, and SHALL show the start of the body as the message, as today

#### Scenario: JSON body sent as plain text
- **WHEN** OpenAI returns an error with a JSON body and a `text/plain` content type
- **THEN** the plugin SHALL still read the body's error fields

#### Scenario: Fields per provider
- **WHEN** a request fails
- **THEN** Claude errors SHALL be read from `error.type` and `error.details.error_code`, OpenAI errors from `error.code`, `error.type` and `error.param`, and Gemini errors from `error.status` and `details[].reason`

### Requirement: Billing, quota and spend-limit errors are not called retryable

A billing, payment, quota or spend-limit error SHALL get a suggestion that points at the provider's billing or limits settings, and SHALL NOT advise waiting and retrying.

#### Scenario: OpenAI quota or spend code
- **WHEN** OpenAI returns HTTP 429 with `error.code` `credit_balance_exhausted`, `organization_spend_limit_exceeded`, `project_spend_limit_exceeded` or `organization_usage_limit_exceeded`, or with `error.type` `insufficient_quota`
- **THEN** the suggestion SHALL point at OpenAI's billing or limits settings and SHALL NOT advise retrying

#### Scenario: Claude billing error
- **WHEN** Claude returns HTTP 402 with `error.type` `billing_error`
- **THEN** the suggestion SHALL point at the Claude Console's billing settings

#### Scenario: Claude spend cap reached
- **WHEN** Claude returns HTTP 429 with `error.details.error_code` `enforced_spend_limit_reached`
- **THEN** the suggestion SHALL say the organization's spend cap is reached and SHALL NOT advise retrying

#### Scenario: Claude user-set usage limit reached
- **WHEN** Claude returns HTTP 400 with `error.type` `invalid_request_error` and a message that starts with "You have reached your specified"
- **THEN** the suggestion SHALL point at the usage limits in the Claude Console

#### Scenario: Gemini payment required
- **WHEN** Gemini returns HTTP 402
- **THEN** the suggestion SHALL point at the Gemini API billing settings and SHALL NOT advise retrying

### Requirement: Rate-limit and overload errors

A plain rate-limit error, and an overloaded or unavailable provider, SHALL get a suggestion to wait and try again. The plugin SHALL NOT retry the request automatically.

#### Scenario: Plain rate limit
- **WHEN** a provider returns HTTP 429 whose body names no quota, billing or spend-limit cause
- **THEN** the suggestion SHALL say the request was rate limited and to wait and try again

#### Scenario: Provider overloaded
- **WHEN** Claude returns HTTP 529, or a provider returns HTTP 503
- **THEN** the suggestion SHALL say the provider is overloaded or unavailable and to try again shortly

### Requirement: Key and permission errors per provider

A rejected API key SHALL get the "check your API key" suggestion whatever status the provider uses for it. Gemini rejects an invalid key with HTTP 400 and reason `API_KEY_INVALID`. A Gemini permission error SHALL also get a note that Google rejects or blocks older keys not restricted to the Gemini API, and that a new Google AI Studio key fixes it. Google documents no distinct error for such keys, so the note names a possible cause.

#### Scenario: Gemini invalid key
- **WHEN** Gemini returns HTTP 400 with a `details[].reason` of `API_KEY_INVALID`
- **THEN** the suggestion SHALL be to check the API key in the Direct API settings
- **AND** the suggestion SHALL NOT carry the note about unrestricted keys

#### Scenario: Other 400 from Gemini
- **WHEN** Gemini returns HTTP 400 with any other reason
- **THEN** the plugin SHALL NOT suggest checking the API key

#### Scenario: Gemini permission error
- **WHEN** Gemini returns HTTP 403 with `error.status` `PERMISSION_DENIED`, or HTTP 403 with no recognized error field
- **THEN** the suggestion SHALL say to check the API key in the Direct API settings
- **AND** it SHALL say that older keys not restricted to the Gemini API are rejected or blocked, and that a new key from Google AI Studio fixes it
- **AND** the provider's own message SHALL be kept

#### Scenario: Other providers' permission errors are unchanged
- **WHEN** Claude or OpenAI returns HTTP 403
- **THEN** the suggestion SHALL be to check the API key, with no note about Gemini keys

### Requirement: OpenAI service tier not allowed

When OpenAI rejects a request with HTTP 400 and `error.param` `service_tier`, the plugin SHALL keep OpenAI's message and SHALL suggest checking which service tiers the OpenAI project allows. The plugin names no service tier, so the request resolved to the project's default.

#### Scenario: Disallowed service tier
- **WHEN** OpenAI returns HTTP 400 with `error.type` `invalid_request_error` and `error.param` `service_tier`
- **THEN** the suggestion SHALL point at the OpenAI project's allowed service tiers

### Requirement: Provider request ID in errors

When a failed response carries a provider request ID (Claude's `request-id` header or body `request_id`, OpenAI's `x-request-id` header), the error SHALL show it, labelled as the request ID to quote to the provider's support, and the plugin SHALL log it. An absent ID SHALL add nothing.

#### Scenario: Claude error with request ID
- **WHEN** Claude returns an error with a `request-id` header
- **THEN** the error SHALL show that request ID

#### Scenario: Claude body only
- **WHEN** Claude returns an error with no `request-id` header and a body `request_id`
- **THEN** the error SHALL show the body's request ID

#### Scenario: OpenAI error with request ID
- **WHEN** OpenAI returns an error with an `x-request-id` header
- **THEN** the error SHALL show that request ID

#### Scenario: No request ID
- **WHEN** a provider returns an error with no request ID, as Gemini does
- **THEN** the error SHALL show no request-ID text

### Requirement: Error suggestions on every Direct API surface

Every surface that reports a Direct API failure SHALL show the suggestion with the provider's message: Settings Test, Generate, Generate All, Fast-Forward, Explore and Verify. Mapped messages that replace the provider's (the Claude workspace errors) and the OpenAI Organization/Project 401 suggestion SHALL keep their wording and precedence.

#### Scenario: Test shows the classified suggestion
- **WHEN** Test fails with a billing, quota, spend-limit, rate-limit or overload error
- **THEN** the Test result SHALL show that error's suggestion, not only the raw message

#### Scenario: Test keeps the key wording
- **WHEN** Test fails with a 401 or 403 and no OpenAI Organization or Project ID is configured
- **THEN** the Test result SHALL say to check the API key, as today

#### Scenario: Test explains a Gemini permission error
- **WHEN** Test fails because Gemini returned a permission error
- **THEN** the Test result SHALL say to check the API key and SHALL add the note about older unrestricted keys and creating a new key in Google AI Studio

#### Scenario: Explore shows the suggestion
- **WHEN** an Explore request over Direct API fails with an error that has a suggestion
- **THEN** the Explore panel and its notification SHALL show the suggestion with the message

#### Scenario: Verify shows the suggestion
- **WHEN** Verify's correctness check fails with an error that has a suggestion
- **THEN** the "check unavailable" finding SHALL include the suggestion

#### Scenario: Claude workspace message keeps precedence
- **WHEN** Claude returns one of the workspace-selection errors
- **THEN** the plugin SHALL show the mapped workspace message, as today, with the request ID added

### Requirement: Local History label before Direct API writes

Before every Direct API write of an artifact, the plugin SHALL save unsaved editor changes to the files it will write, then put an IDE Local History label naming the artifact ("OpenSpec: before generating `<artifact>`", or "before regenerating" for Regenerate). The plugin SHALL NOT store any history of its own.

#### Scenario: Regenerate is labelled before it writes
- **WHEN** the user accepts a Direct API Regenerate of `design`
- **THEN** a Local History label "OpenSpec: before regenerating design" SHALL be put before `design.md` is written

#### Scenario: Generate is labelled before it writes
- **WHEN** Direct API generates `tasks` from a READY chip, Generate All Remaining, Fast-Forward or Continue
- **THEN** a Local History label "OpenSpec: before generating tasks" SHALL be put before the file is written

#### Scenario: Unsaved edits are recorded first
- **WHEN** a file the write will replace has unsaved changes in an editor
- **THEN** those changes SHALL be saved before the label is put, so the label's earlier content is the text the user had

#### Scenario: Nothing is labelled when nothing is written
- **WHEN** the user rejects a Regenerate review, or the write is refused
- **THEN** no label SHALL be put

#### Scenario: Nothing is stored by the plugin
- **WHEN** any Direct API write completes
- **THEN** the plugin SHALL NOT have written any copy of the earlier content to the OpenSpec tree, settings or any other file

### Requirement: Compare with previous after Regenerate

After an accepted Direct API Regenerate that changed at least one existing file, the confirmation popover SHALL offer "Compare with previous", which opens a diff of the text the user reviewed against the text written, one file after another when the artifact has several. The earlier text SHALL be kept only in memory for that diff. For the specs artifact, the popover SHALL keep its "Diff vs current spec" link as well.

#### Scenario: Compare a regenerated file
- **WHEN** the user accepts a Regenerate of `design` and chooses "Compare with previous"
- **THEN** a diff SHALL open with the reviewed `design.md` text on the left and the written text on the right

#### Scenario: A regeneration that only created files
- **WHEN** every file an accepted Regenerate wrote is new
- **THEN** the popover SHALL NOT offer "Compare with previous"

#### Scenario: Specs keep their diff link
- **WHEN** the user accepts a Regenerate of `specs` that changed an existing delta spec
- **THEN** the popover SHALL offer both "Compare with previous" and "Diff vs current spec"

### Requirement: Gemini requests are not stored by Google

Every Gemini generation request the plugin sends SHALL ask Google not to store it, using the request-level `store` field set to false at the top level of the request body. The request-level field takes precedence over the project's own setting, so the opt-out applies whatever the project's logging setting is. The plugin SHALL NOT offer a setting that turns storage back on.

#### Scenario: A generation request opts out
- **WHEN** the plugin sends any Gemini generation request, from Generate, Generate All Remaining, Fast-Forward, Continue, Regenerate, Explore or Verify
- **THEN** the request body SHALL carry `"store": false` at its top level

#### Scenario: Not inside the generation settings
- **WHEN** the plugin builds a Gemini request body
- **THEN** `store` SHALL NOT appear inside `generationConfig`, which Google rejects

#### Scenario: Other providers are unchanged
- **WHEN** the plugin sends a Claude or OpenAI request
- **THEN** the request body SHALL NOT carry a `store` field

### Requirement: Retired or unavailable model errors

When a provider answers with its documented model-not-found error, the plugin SHALL suggest that the model is retired or not available to this key, and SHALL say where to choose another model. The provider's own message, which names the model, SHALL be kept. This applies to every Direct API surface.

#### Scenario: OpenAI model not found
- **WHEN** OpenAI returns `error.code` `model_not_found`, with HTTP 404 or any other status
- **THEN** the suggestion SHALL say the model is retired or not available to this key and SHALL point at the Direct API model setting and the tool window's model selector

#### Scenario: Gemini model not found
- **WHEN** Gemini returns HTTP 404 with `error.status` `NOT_FOUND` and a message naming the model (`models/…`)
- **THEN** the suggestion SHALL be the same model-not-found suggestion

#### Scenario: Claude model not found
- **WHEN** Claude returns HTTP 404 with `error.type` `not_found_error` and a message that does not name a workspace
- **THEN** the suggestion SHALL be the same model-not-found suggestion

#### Scenario: Claude workspace not found keeps its message
- **WHEN** Claude returns HTTP 404 with `error.type` `not_found_error` and a message that starts with "Workspace"
- **THEN** the plugin SHALL show the workspace-not-found message as today, and SHALL NOT give the model-not-found suggestion

#### Scenario: A retired model and an unknown id read the same
- **WHEN** the saved model is one the provider has retired, or an id that never existed
- **THEN** the plugin SHALL give the same model-not-found suggestion, because the providers answer both the same way

#### Scenario: A 404 without the model-not-found field
- **WHEN** a provider returns HTTP 404 whose body carries no model-not-found field
- **THEN** the plugin SHALL NOT give the model-not-found suggestion

#### Scenario: A Gemini 404 for something other than a model
- **WHEN** Gemini returns HTTP 404 with `error.status` `NOT_FOUND` and a message that names no model
- **THEN** the plugin SHALL NOT give the model-not-found suggestion

### Requirement: A saved model the provider no longer lists is pointed out

When Settings has fetched the provider's live model list successfully and the selected model isn't in it, the plugin SHALL show a hint by the Model field saying the model isn't in the provider's current list for this key, may have been retired or routed to another model, and that a model from the list should be chosen. The hint SHALL name no replacement model, and SHALL show nothing on a failed or absent fetch.

#### Scenario: A model the provider no longer lists
- **WHEN** the Gemini model list is fetched successfully and the selected model is `gemini-2.5-pro`, which the list doesn't include
- **THEN** Settings SHALL show the hint by the Model field, naming `gemini-2.5-pro` and Gemini

#### Scenario: A model in the list
- **WHEN** the selected model is in the fetched list
- **THEN** Settings SHALL show no hint

#### Scenario: Choosing another model
- **WHEN** the hint is showing and the user selects a model from the fetched list
- **THEN** the hint SHALL disappear

#### Scenario: No list to judge by
- **WHEN** no list has been fetched, the fetch failed and the selector shows the static defaults, or the provider, key, Workspace, Org or Project changed since the fetch
- **THEN** Settings SHALL show no hint, because the list says nothing about what the provider now offers this key

#### Scenario: An incomplete list
- **WHEN** the provider's response says more pages exist (`nextPageToken`, or `has_more: true`)
- **THEN** Settings SHALL show no hint

#### Scenario: A fetch that finishes after a provider switch
- **WHEN** the user switches provider while a model-list fetch is running
- **THEN** that fetch SHALL NOT repopulate the selector or produce a hint

#### Scenario: A Claude alias for a dated model
- **WHEN** the selected Claude model is `claude-sonnet-4-5` and the list holds `claude-sonnet-4-5-20250929`
- **THEN** Settings SHALL treat it as listed and show no hint

#### Scenario: A Gemini id written with its prefix
- **WHEN** the selected Gemini model is written `models/gemini-3.8-flash` and the list holds `gemini-3.8-flash`
- **THEN** Settings SHALL treat it as listed and show no hint
