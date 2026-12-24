# Open Bank Project - Introductory Documentation

This document serves as an overview of the Open Bank Project (OBP) technology ecosystem and related tools.
It provides an introduction to its key components, architecture, deployment and management approaches and capabilities.

For more detailed information or the sources of truths, please refer to the individual repository READMEs or contact TESOBE for commercial licences and support.

**Version:** 0.7.0
**Last Updated:** November 2026
**License:** Copyright TESOBE GmbH 2026 - AGPL V3

---

## Table of Contents

1. [Executive Summary](#executive-summary)
2. [System Architecture](#system-architecture)
3. [Component Descriptions](#component-descriptions)
   - 3.1 [OBP-API (Core Server)](#31-obp-api-core-server)
   - 3.2 [API Explorer II](#32-api-explorer-ii)
   - 3.3 [API Manager II](#33-api-manager-ii)
   - 3.4 [Opey II (AI Agent)](#34-opey-ii-ai-agent)
   - 3.5 [OBP-OIDC (Development Provider)](#35-obp-oidc-development-provider)
   - 3.6 [Keycloak Integration (Production Provider)](#36-keycloak-integration-production-provider)
   - 3.7 [OBP-Hola](#37-obp-hola)
   - 3.8 [OBP-SEPA-Adapter](#38-obp-sepa-adapter)
   - 3.9 [OBP-Rabbit-Cats-Adapter](#39-obp-rabbit-cats-adapter)
   - 3.10 [Connectors](#310-connectors)
   - 3.11 [Adapters](#311-adapters)
   - 3.12 [Message Docs](#312-message-docs)
   - 3.13 [OBP-MCP (Model Context Protocol Server)](#313-obp-mcp-model-context-protocol-server)
   - 3.14 [OBP-Sentinel](#314-obp-sentinel)
   - 3.15 [OBP Bank Node](#315-obp-bank-node)
   - 3.16 [OBP Cohort](#316-obp-cohort)
   - 3.17 [Conformator](#317-conformator)
   - 3.18 [OBP-Stripe](#318-obp-stripe)
4. [Standards Compliance](#standards-compliance)
5. [Installation and Configuration](#installation-and-configuration)
6. [Migration Scripts and Migration Script Logs](#migration-scripts-and-migration-script-logs)
7. [Authentication and Security](#authentication-and-security)
8. [Access Control and Security Mechanisms](#access-control-and-security-mechanisms)
   - 8.1 [Role-Based Access Control (RBAC)](#81-role-based-access-control-rbac)
   - 8.2 [Consent Management](#82-consent-management)
   - 8.3 [Views System](#83-views-system)
   - 8.4 [Rate Limiting](#84-rate-limiting)
   - 8.5 [Attribute-Based Access Control (ABAC)](#85-attribute-based-access-control-abac)
   - 8.6 [User Attributes and Personal Data Fields](#86-user-attributes-and-personal-data-fields)
   - 8.7 [Entitlements and Scopes](#87-entitlements-and-scopes)
   - 8.8 [Maker/Checker for Transaction Requests](#88-makercchecker-for-transaction-requests)
   - 8.9 [Mandates](#89-mandates)
   - 8.10 [Security Best Practices](#810-security-best-practices)
9. [Use Cases](#use-cases)
10. [Monitoring, Logging, and Troubleshooting](#monitoring-logging-and-troubleshooting)
11. [API Documentation and Service Guides](#api-documentation-and-service-guides)
12. [Deployment Workflows](#deployment-workflows)
13. [Development Guide](#development-guide)
14. [Roadmap and Future Development](#roadmap-and-future-development)
15. [Appendices](#appendices)

---

## 1. Executive Summary

### 1.1 About Open Bank Project

The Open Bank Project (OBP) is an open-source RESTful API platform for banks that enables Open Banking, PSD2, XS2A, and Open Finance compliance. It provides a comprehensive ecosystem for building financial applications with standardized API interfaces.

**Core Value Proposition:**

- **Tagline:** "Bank as a Platform. Transparency as an Asset"
- **Mission:** Enable account holders to interact with their bank using a wider range of applications and services
- **Key Features:**
  - **Transparency & Privacy**: Configurable data sharing with views, data blurring to preserve sensitive information
  - **Data Enrichment**: Add tags, comments, images, and metadata to transactions
  - **Multi-Bank Abstraction**: Universal API layer across different core banking systems
  - **Flexible Authentication**: OAuth 2.0, OpenID Connect, Direct Login, Gateway Login
  - **Comprehensive Banking APIs**: 1000+ endpoints covering accounts, payments, customers, KYC, cards, products
  - **Real-Time & Batch Operations**: Support for both synchronous and asynchronous processing

### 1.2 Core Feature Categories

#### 1.2.1 Account & Banking Operations

- **Account Management**: Account creation, updates, attributes, account holders, account applications
- **Balance & Transaction History**: Real-time balances, transaction retrieval with rich filtering
- **Multi-Account Support**: Manage multiple accounts across different banks
- **Account Views**: Granular permission system (Owner, Public, Accountant, Auditor, custom views)
- **Account Attributes**: Flexible key-value attribute system for extending account metadata

#### 1.2.2 Payment & Transfer Services

- **Transaction Requests**: SEPA, COUNTERPARTY, SANDBOX, FREE_FORM, ACCOUNT, ACCOUNT_OTP
- **Payment Initiation**: Single and bulk payments with SCA (Strong Customer Authentication)
- **Standing Orders**: Recurring payment management
- **Direct Debits**: Direct debit mandate management
- **Transaction Challenges**: OTP and challenge-response for payment authorization
- **Signing Baskets**: Batch payment approval workflows
- **Maker/Checker Separation**: Enforce that the creator and approver of a transaction request are different users
- **Transaction Attributes**: Custom metadata on transactions
- **Utility and Bill Payments** (v7.0.0): the UTILITY transaction request type, for example a prepaid electricity token or a bill payment, with a payee lookup first and an optional callback when the result arrives
- **Payment Promises and Netting** (v7.0.0): payments between banks can be held as promises, carrying the payer's originator information (FATF Recommendation 16), and settled later as one net transaction per pair of banks
- **Amount Precision**: an amount with more decimal places than its currency allows is refused, never rounded or cut off

#### 1.2.3 Customer & KYC Management

- **Customer Profiles**: Comprehensive customer data management
- **Customer Attributes**: Extensible customer metadata (address, DOB, dependants, tax residence)
- **Customer-Account Linking**: Associate customers with accounts
- **KYC Processes**: KYC checks, documents, media uploads, status tracking
- **CRM Integration**: Customer relationship management features
- **Consent Management**: PSD2-compliant consent workflows for data access
- **Customer Emails** (v7.0.0): send a plain-text email to a Customer at the address on their record, without the address being revealed
- **Files** (v7.0.0): store documents and photographs, attach them to Customers and other records, share them with Users, and publish them

#### 1.2.4 Card Management

- **Card Lifecycle**: Create, update, retrieve card information
- **Card Attributes**: Flexible metadata for cards (limits, features, preferences)
- **Card Controls**: Activate, deactivate, set limits

#### 1.2.5 Product & Fee Management

- **Banking Products**: Accounts, loans, credit cards, savings products
- **Product Attributes**: Configurable product metadata
- **Product Collections**: Group products into collections
- **Fee Management**: Product fees, charges, pricing information
- **Product Catalog**: Searchable product offerings
- **API Products and Subscriptions** (v7.0.0): an API Product is a plan for applications: its endpoints, rate limits and monthly price. A Consumer subscribes to it, and the subscription's status grants or removes access. Payment is left to a billing system, such as OBP-Stripe

#### 1.2.6 Branch & ATM Services

- **Branch Management**: Branch locations, opening hours, services, attributes
- **ATM Management**: ATM locations, capabilities, accessibility features
- **Location Services**: Geographic search and filtering
- **Service Availability**: Real-time status and feature information

#### 1.2.7 Authentication & Authorization

- **Multiple Auth Methods**: OAuth 2.0, OpenID Connect (OIDC) with multiple concurrent providers, Direct Login, Gateway Login, Sign-In With Ethereum
- **Consumer Management**: API consumer registration and key management, grant types, and Platform Apps (applications that act as themselves). Developers read their own Consumers, usage and subscriptions under `/my/consumers` without a Role
- **Token Management**: Access token lifecycle management
- **Consent Management**: PSD2-compliant consent workflows (AIS, PIS, PIIS)
- **User Locks**: Account security with failed login attempt tracking

#### 1.2.8 Access Control & Security

- **Role-Based Access Control**: 490+ granular static roles, granted at a bank or at system level
- **Entitlements**: Fine-grained permission system for API access
- **Entitlement Requests**: User-initiated permission request workflows
- **Groups**: named lists of Roles, granted to many Users at once and kept in step with sync-members
- **Views System**: Account data visibility control (owner, public, accountant, auditor, custom)
- **Consumer Account Access** (v7.0.0): a view of an account granted to an application, so a service can act on the account as itself
- **Entitlements and Scopes**: a person needs a Role as an Entitlement; a Platform App acting as itself needs it as a Scope
- **Tenants** (v7.0.0): the customers of the operator of an OBP instance
- **Organisations** (v7.0.0): a team, such as a fintech, that owns Consumers together, so they stay with the team when someone leaves. Dynamic Entity records can be shared with an Organisation's members
- **Mandates**: Corporate account governance with provisions, signatory panels, and multi-signature approval

#### 1.2.9 Extensibility & Customization

- **Spaces**: Dynamic Entities, Dynamic Resource Docs and Files live in a space: a bank, or `SYS` for the system space
- **Dynamic Endpoints**: Create custom API endpoints without code deployment
- **Dynamic Entities**: Define custom data models dynamically, with field-level read and write Roles, and a record of who created and last changed each record
- **Row-Level Access**: share single Dynamic Entity records with Users or with an Organisation's members, while holders of the entity's Get Role can still read every record
- **Dynamic Entity Webhooks**: notify an outside system when records are created, updated or deleted
- **Domain APIs**: publish a space's Dynamic Entities and Dynamic Resource Docs under a base path of their own, with their own OpenAPI document
- **Dynamic Resource Documentation**: Custom endpoint documentation
- **Dynamic Message Docs**: Custom connector message documentation
- **Endpoint Mapping**: Route custom paths to existing endpoints
- **Connector Architecture**: Pluggable adapters for different banking systems
- **Method Routing**: Route connector calls to different implementations

#### 1.2.10 Regulatory & Compliance

- **Multi-Standard Support**: Open Bank Project, Berlin Group NextGenPSD2, UK Open Banking
- **PSD2 Compliance**: SCA, consent management, TPP access
- **Regulated Entities**: Manage regulatory registrations
- **Tax Residence**: Customer tax information management
- **Audit Trails**: Comprehensive logging and tracking, including who acted on behalf of whom
- **Data Retention** (v7.0.0): retention policies per space, saying how long records are kept and what happens to them after
- **Safe Deletion**: the cascade-delete endpoints are off unless `allow_cascade_delete` is set

#### 1.2.11 Integration & Interoperability

- **Webhooks**: Event-driven notifications for account and transaction events
- **Foreign Exchange**: FX rate management and conversion, rounded to the decimal places of the target currency
- **Asset Registry** (v7.0.0): every ISO 4217 currency, precious metal and accounting unit, crypto assets, and assets a bank issues (deposit tokens, stablecoins, bonds, fund shares), each with its own decimal places
- **API Collections**: Group related endpoints into collections
- **API Versioning**: Multiple concurrent API versions (v1.2.1 through v7.0.0)
- **Standard Adapters**: Pre-built integrations for common banking standards

#### 1.2.12 Performance & Scalability

- **Rate Limiting**: Consumer-based rate limits (Redis or in-memory), per-IP limits for anonymous callers, and IP penalties an operator can set on one address
- **Telemetry**: request, connector, cache, database pool and memory figures for Prometheus and Grafana
- **Traffic Sources and Deployment Checks**: where traffic comes from, and whether the deployment is set up well
- **Caching**: Multi-layer caching strategy with ETags
- **Metrics & Monitoring**: API usage metrics, performance tracking
- **Database Support**: PostgreSQL, Oracle, MySQL, MS SQL Server, H2
- **Pekko Integration**: Actor-based concurrency model (Pekko is the renamed Akka fork; the connector and props names still read `akka`)
- **Connection Pooling**: Efficient database connection management

#### 1.2.13 Developer Experience

- **API Explorer II**: Interactive API documentation and testing (Vue.js/TypeScript)
- **Swagger/OAS**: OpenAPI specification support
- **Sandbox Mode**: Test environment with mock data
- **Comprehensive Documentation**: Glossary, Resource Docs with Auto-generated API docs from code
- **API Manager II**: Admin interface for API governance (SvelteKit/TypeScript)
- **Web UI Props**: Configurable UI properties

#### 1.2.14 Advanced Features

- **Counterparty Limits**: Transaction limits for counterparties
- **User Refresh**: Synchronize user data from external systems
- **Migration Tools**: Database migration and data transformation utilities
- **Scheduler**: Background job processing
- **AI Integration**: Opey II conversational banking assistant
- **Blockchain Integration**: Cardano and Ethereum connectors
- **Metadata and Search**: Metadata and Full-text search across transactions and entities
- **Social Media**: Social media handle management for accounts

### 1.2.15 Technical Capabilities

- **Multi-Standard Support:** Open Bank Project, Berlin Group NextGenPSD2, UK Open Banking
- **Authentication Methods:** OAuth 2.0, OpenID Connect (OIDC) with multiple concurrent providers, Direct Login, Gateway Login, Sign-In With Ethereum
- **Extensibility:** Dynamic endpoints, dynamic entities, connector architecture, method routing
- **Rate Limiting:** Built-in support with Redis or in-memory backends
- **Multi-Database Support:** PostgreSQL, Oracle, MySQL, MS SQL Server, H2
- **Internationalization:** Multi-language support
- **API Versions:** Multiple concurrent versions (v1.2.1 through v7.0.0)
- **Deployment Options:** Standalone, Docker, Kubernetes, cloud-native
- **Data Formats:** JSON, XML support
- **Error Handling:** 890+ distinct error codes with detailed messages

### 1.3 Key Components

- **OBP-API:** Core RESTful API server (Scala, http4s and Cats Effect)
- **API Explorer II:** Interactive API documentation and testing tool (Vue.js/TypeScript)
- **API Manager II:** Administration interface for managing APIs and consumers (SvelteKit/TypeScript)
- **Opey II:** AI-powered conversational banking assistant (Python/LangGraph)
- **OBP-OIDC:** Development OpenID Connect provider for testing
- **Keycloak Integration:** Production-grade OIDC provider support
- **OBP Portal:** Developer portal where people sign up, register applications and try the API
- **OBP-MCP:** Model Context Protocol server, so AI agents can find and call OBP endpoints
- **OBP-Sentinel (OBP Senti):** Watches running OBP instances and suggests the improvements that matter most
- **OBP Bank Node:** Runs inside a bank's network and connects its core banking system to an OBP instance run by a platform operator
- **OBP Cohort:** Runs startup programmes, from the call for applications to graduation
- **Conformator:** Tests open banking APIs against the agreed standard and issues signed conformance reports
- **OBP-Stripe:** Takes card payments for API Product Subscriptions through Stripe

---

## 2. System Architecture

### 2.1 High-Level Architecture

```
┌─────────────────┐  ┌─────────────────┐  ┌─────────────────┐  ┌───────────────────────────────┐
│ API Explorer II │  │ API Manager II  │  │    Opey II      │  │   Client Applications         │
│   (Frontend)    │  │   (Admin UI)    │  │   (AI Agent)    │  │ (Web/Mobile Apps, TPP, etc.)  │
└────────┬────────┘  └────────┬────────┘  └────────┬────────┘  └────────┬──────────────────────┘
         │                    │                    │                    │
         └────────────────────┴────────────────────┴────────────────────┘
                                       │
                                       │ HTTPS/REST API
                                       │
                   ┌───────────────────┴───────────────────┐
                   │        OBP API Dispatch               │
                   └───────────────────┬───────────────────┘
                                       │
                                       ▼
                   ┌───────────────────────────────────────┐
                   │         OBP-API Core                  │
                   │   (Scala, http4s, Cats Effect)        │
                   │                                       │
                   │  ┌─────────────────────────────────┐  │
                   │  │   Client Authentication         │  │
                   │  │   (Consumer Keys, Certs)        │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │      Rate Limiting              │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │   Authentication Layer          │  │
                   │  │   (OAuth/OIDC/Direct)           │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │   Authorization Layer           │  │
                   │  │   (Roles & Entitlements)        │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │      API Endpoints              │  │
                   │  │      (Multiple Versions)        │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │      Views                      │  │
                   │  │      (Data Filtering)           │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │      OBP Models                 │  │
                   │  │      (Data Structures)          │  │
                   │  └──────────────┬──────────────────┘  │
                   │                 │                     │
                   │  ┌──────────────▼──────────────────┐  │
                   │  │      Connector Layer            │  │
                   │  │   (Pluggable Adapters)          │  │
                   │  └──────────────┬──────────────────┘  │
                   └─────────────────┼─────────────────────┘
                                     │
                  ┌──────────────────┴──────────────────┐
                  │                                     │
                  ▼                                     ▼
       ┌─────────────────────┐         ┌───────────────────────────────┐
       │      Direct         │         │      Adapter Layer            │
       │     (Mapped)        │         │      (Any Language)           │
       └──────────┬──────────┘         └──────────────┬────────────────┘
                  │                                   │
                  └───────────────┬───────────────────┘
                                  │
            ┌─────────────────────┼─────────────────────┐
            │                     │                     │
            ▼                     ▼                     ▼
     ┌─────────────────┐   ┌─────────────────┐   ┌─────────────────────┐
     │   PostgreSQL    │   │      Redis      │   │  Core Banking       │
     │    (OBP DB)     │   │     (Cache)     │   │    Systems          │
     │                 │   │                 │   │ (via Connectors /   │
     │                 │   │                 │   │     Adapters)       │
     └─────────────────┘   └─────────────────┘   └─────────────────────┘
```

### 2.2 Component Interaction Workflow

1. **Client Request:** Application sends authenticated API request
2. **Rate Limiting:** Request checked against consumer limits (Redis)
3. **Authentication:** Token validated (OAuth/OIDC/Direct Login)
4. **Authorization:** User entitlements checked against required roles
5. **API Processing:** Request routed to appropriate API version endpoint
6. **Connector Execution:** Data retrieved/modified via connector to backend
7. **Response:** JSON response returned to client with appropriate data views

### 2.3 Deployment Topologies

#### Single Server Deployment

```
┌────────────────────────────────────┐
│         Single Server              │
│                                    │
│  ┌──────────────────────────────┐  │
│  │      OBP-API (HTTP4S)        │  │
│  └──────────────────────────────┘  │
│  ┌──────────────────────────────┐  │
│  │      PostgreSQL              │  │
│  └──────────────────────────────┘  │
│  ┌──────────────────────────────┐  │
│  │         Redis                │  │
│  └──────────────────────────────┘  │
└────────────────────────────────────┘
```

#### Distributed Deployment with Akka Remote (requires extra licence / config)

```
┌─────────────────┐         ┌─────────────────┐
│   API Layer     │         │   Data Layer    │
│   (DMZ)         │ Akka    │   (Secure Zone) │
│                 │ Remote  │                 │
│  OBP-API        │◄───────►│  OBP-API        │
│  (HTTP Server)  │         │  (Connector)    │
│                 │         │                 │
│  No DB Access   │         │  PostgreSQL     │
│                 │         │  Core Banking   │
└─────────────────┘         └─────────────────┘
```

### 2.4 Technology Stack

**Backend (OBP-API):**

- Language: Scala 3
- Framework: HTTP4S (API logic and runtime server); Lift is used only for `Box`, JSON and a few utilities
- Build Tool: Maven 3
- Server: HTTP4S (Ember) - standalone executable JAR, no application server required
- Concurrency: Cats Effect IO for request handling; Pekko (the renamed Akka fork; connector names and props keep the `akka` spelling) for the Akka connector
- Database access: Doobie, with plain SQL for each table's reads and writes
- Database tables: Liquibase creates and changes them at start, from the changelog in `obp-api/src/main/resources/db/changelog/`, for PostgreSQL, H2, MySQL, MariaDB, SQL Server and Oracle
- JDK: OpenJDK 25 (pinned; see `<java.version>` in `pom.xml`)
- Modules: `obp-commons` + `obp-api` (2-module structure)

**Frontend (API Explorer II):**

- Framework: Vue.js 3, TypeScript
- Build Tool: Vite
- UI: Tailwind CSS
- Testing: Vitest, Playwright

**Admin UI (API Manager II):**

- Framework: SvelteKit 2
- Language: TypeScript
- UI: Svelte 5, Tailwind CSS 4
- Auth: OAuth 2.0 / OIDC (Arctic)

**AI Agent (Opey II):**

- Language: Python 3.10+
- Framework: LangGraph, LangChain
- Vector DB: Qdrant
- Web Framework: FastAPI
- API: FastAPI-based service
- Frontend: OBP Portal

**Databases:**

- Primary: PostgreSQL 12+
- Cache: Redis 6+
- Development: H2 (in-memory)
- Support: Postgres and any RDBMS

**OIDC Providers:**

- Production: Keycloak, Google, Yahoo, Auth0, Azure AD
- Development/Testing: OBP-OIDC

---

## 3. Component Descriptions

### 3.1 OBP-API (Core Server)

**Purpose:** Central RESTful API server providing banking operations

**Key Features:**

- Multi-version API support (v1.2.1 - v7.0.0), all served natively by http4s
- Pluggable connector architecture (Mapped, RabbitMQ, Akka, gRPC, REST, stored procedure, Cardano, Ethereum)
- OAuth 2.0/OIDC authentication
- Role-based access control (RBAC)
- Dynamic endpoint creation
- Rate limiting and quotas
- Webhook support
- Sandbox data generation

**Architecture Layers:**

1. **API Layer:** HTTP endpoints, request routing, response formatting
2. **Authentication Layer:** Token validation, session management
3. **Authorization Layer:** Entitlements, roles, scopes
4. **Business Logic:** Account operations, transaction processing
5. **Connector Layer:** Backend system integration
6. **Data Layer:** Database persistence, caching

**Configuration:**

- Properties files: `obp-api/src/main/resources/props/`
  - `default.props` - Development
  - `production.default.props` - Production
  - `test.default.props` - Testing

**Key Props Settings:**

```properties
# Server Mode
server_mode=apis,portal  # Options: portal, apis, apis,portal

# Connector
connector=mapped  # Options: mapped, rabbitmq_vOct2024, akka_vDec2018, rest_vMar2019, grpc_vFeb2026, stored_procedure_vDec2019, star, etc.

# Database
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://localhost:5432/obpdb?user=obp&password=xxx

# Authentication
allow_oauth2_login=true
oauth2.jwk_set.url=http://localhost:9000/obp-oidc/jwks

# Rate Limiting
use_consumer_limits=true
cache.redis.url=127.0.0.1
cache.redis.port=6379

# Admin
super_admin_user_ids=uuid-of-admin-user
```

### 3.2 API Explorer II

**Purpose:** Interactive API documentation and testing interface

**Key Features:**

- Browse all OBP API endpoints
- Interactive API testing with OAuth flow
- Request/response examples
- API collections management
- Multi-language support (EN, ES)
- Swagger integration

**Technology:**

- Frontend: Vue.js 3 + TypeScript
- Backend: Express.js (Node.js)
- Build: Vite
- Testing: Vitest (unit), Playwright (integration)

**Configuration (excerpt):**

```env
# .env file
PUBLIC_OBP_BASE_URL=http://127.0.0.1:8080
OBP_OAUTH_CLIENT_ID=your-client-id
OBP_OAUTH_CLIENT_SECRET=your-client-secret
APP_CALLBACK_URL=http://localhost:5173/api/callback
PORT=5173
```

**Installation:**

```bash
cd OBP-API-EXPLORER/API-Explorer-II
npm install
npm run dev  # Development
npm run build  # Production build
```

**Nginx Configuration:**

```nginx
server {
    location / {
        root /path_to_dist/dist;
        try_files $uri $uri/ /index.html;
    }

    location /api {
        proxy_pass http://localhost:8085;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

### 3.3 API Manager II

**Purpose:** Administrative interface for managing OBP APIs, consumers, and entitlements

**Key Features:**

- Consumer (App) management and configuration
- API metrics viewing and analysis
- User entitlement grant/revoke functionality
- Resource management (branches, etc.)
- Consumer enable/disable control
- OAuth 2.0 / OIDC authentication
- Web UI for administrative tasks

**Technology:**

- Framework: SvelteKit 2
- Language: TypeScript
- UI: Svelte 5, Tailwind CSS 4
- Build: Vite
- Session Storage: Redis
- Authentication: Arctic (OAuth2/OIDC), JWT
- Testing: Vitest (unit), Playwright (E2E)

**Installation (Development):**

```bash
git clone https://github.com/OpenBankProject/API-Manager-II.git
cd API-Manager-II

# Install dependencies
npm install

# Configure environment
cp .env.example .env
# Edit .env with OBP API URL and OAuth credentials

# Run development server
npm run dev
# Access at http://localhost:5173
```

**Installation (Production):**

```bash
npm run build

# Run the built application
node build
```

**Management:**

- Super Admin users can manage roles at `/users`
- Set `super_admin_user_ids` in OBP-API props file (as temporary bootstrap admin user)
- Users need appropriate roles to execute management functions
- Entitlement management requires proper permissions

### 3.4 Opey II (AI Agent)

**Purpose:** Conversational AI assistant for banking operations

**Key Features:**

- Natural language OBP API queries
- Approve / Deny with tracking of Endpoint OperationId per session / once
- Tool Call inspection
- Multi-LLM support (Anthropic, OpenAI, Ollama)
- OBP Resource Docs and Glossary in vector database.
- Vector-based knowledge retrieval
- LangSmith tracing integration
- Consent-based access control

**Architecture:**

- Agent Framework: LangGraph (stateful workflows)
- LLM Integration: LangChain
- Vector Database: Qdrant
- Web Service: FastAPI
- API: FastAPI-based service
- Frontend: OBP Portal

**Supported LLM Providers:**

- Anthropic (Claude)
- OpenAI (GPT-4)
- Ollama (Local models - Llama, Mistral)

**Configuration .env file (excerpt, see .env-example):**

```env
# .env file
# LLM Configuration
MODEL_PROVIDER=anthropic
MODEL_NAME=claude-sonnet-5.5
ANTHROPIC_API_KEY=your-api-key

# OBP Configuration
OBP_BASE_URL=http://127.0.0.1:8080
OBP_USERNAME=your-username
OBP_PASSWORD=your-password
OBP_CONSUMER_KEY=your-consumer-key

# Vector Database
QDRANT_HOST=localhost
QDRANT_PORT=6333

# Tracing (Optional)
LANGCHAIN_TRACING_V2=true
LANGCHAIN_API_KEY=lsv2_pt_xxx
LANGCHAIN_PROJECT=opey-agent
```

**Installation (local/development):**

```bash
cd OPEY/OBP-Opey-II
poetry install
poetry shell

# Create vector database
mkdir src/data
python src/scripts/populate_vector_db.py

# Run API service
python src/run_service.py  # Backend API (port 8000)

# Access via OBP Portal frontend
```

**OBP-API Configuration for Opey:**

```properties
# In OBP-API props file
skip_consent_sca_for_consumer_id_pairs=[{ \
    "grantor_consumer_id": "<api-explorer-consumer-id, or portal-consumer-id>",\
    "grantee_consumer_id": "<opey-consumer-id>" \
}]
```

**Logging Features:**

- Automatic username extraction from JWT tokens
- Function-level log identification
- Request/response tracking
- JWT field priority: email → name → preferred_username → sub → user_id

### 3.5 OBP-OIDC (Development Provider)

**Purpose:** Lightweight OIDC provider for development and testing

**Key Features:**

- Full OpenID Connect support
- JWT token generation
- JWKS endpoint
- Discovery endpoint (.well-known)
- User authentication simulation
- Development-friendly configuration

**Configuration (excerpt):**

```properties
# In OBP-API props
oauth2.oidc_provider=obp-oidc
oauth2.obp_oidc.host=http://localhost:9000
oauth2.obp_oidc.issuer=http://localhost:9000/obp-oidc
oauth2.obp_oidc.well_known=http://localhost:9000/obp-oidc/.well-known/openid-configuration
oauth2.jwk_set.url=http://localhost:9000/obp-oidc/jwks

# OpenID Connect Client
openid_connect_1.button_text=OBP-OIDC
openid_connect_1.client_id=obp-api-client
openid_connect_1.client_secret=your-secret
openid_connect_1.callback_url=http://localhost:8080/auth/openid-connect/callback
openid_connect_1.endpoint.discovery=http://localhost:9000/obp-oidc/.well-known/openid-configuration
openid_connect_1.endpoint.authorization=http://localhost:9000/obp-oidc/auth
openid_connect_1.endpoint.userinfo=http://localhost:9000/obp-oidc/userinfo
openid_connect_1.endpoint.token=http://localhost:9000/obp-oidc/token
openid_connect_1.endpoint.jwks_uri=http://localhost:9000/obp-oidc/jwks
openid_connect_1.access_type_offline=true
```

### 3.6 Keycloak Integration (Production Provider)

**Purpose:** Enterprise-grade OIDC provider for production deployments

**Key Features:**

- Full OIDC/OAuth2 compliance
- User federation
- Multi-realm support
- Social login integration
- Advanced authentication flows
- User management UI

**Configuration:**

```properties
# In OBP-API props
oauth2.oidc_provider=keycloak
oauth2.keycloak.host=http://localhost:7070
oauth2.keycloak.realm=master
oauth2.keycloak.issuer=http://localhost:7070/realms/master
oauth2.jwk_set.url=http://localhost:7070/realms/master/protocol/openid-connect/certs

# OpenID Connect Client
openid_connect_1.button_text=Keycloak
openid_connect_1.client_id=obp-client
openid_connect_1.client_secret=your-secret
openid_connect_1.callback_url=http://localhost:8080/auth/openid-connect/callback
openid_connect_1.endpoint.discovery=http://localhost:7070/realms/master/.well-known/openid-configuration
```

Pre-built Keycloak image with OBP Keycloak provider:

```bash
docker pull openbankproject/obp-keycloak:main-themed
```

---

### 3.7 OBP-Hola

**Purpose:** Reference implementation for OAuth2 authentication and consent flow testing

**Overview:**

OBP-Hola is a Java/Spring Boot application that demonstrates and tests OBP authentication, consent creation, and data access via OBP API. It serves as a reference implementation for developers integrating with OBP's consent framework.

**Key Features:**

- **OAuth2 Flow Testing:** Complete OAuth2 authorization code flow implementation
- **Multi-Standard Support:** UK Open Banking, Berlin Group, and OBP styles
- **Consent Management:** Create, view, and test consent flows
- **mTLS Support:** Certificate-based authentication testing
- **JWS Signing:** Request signing for enhanced security profiles
- **Interactive UI:** Web interface for testing consent scenarios

**Supported Standards:**

- UK Open Banking (Account Information & Payment Initiation)
- Berlin Group NextGenPSD2 (AIS/PIS)
- OBP native consent flows

**Dependencies:**

- **OBP-API:** Core banking API
- **An OIDC provider:** OBP-OIDC (development) or Keycloak (production)

**Use Cases:**

- Testing consent creation and authorization flows
- Validating OAuth2 integration
- Demonstrating PSD2 compliance workflows
- Training and reference for TPP developers
- Automated testing with OBP-Selenium integration

**Configuration:**

```properties
# OAuth2 Server
oauth2.public_url=https://oauth2.example.com

# OBP API
obp.base_url=https://api.example.com

# Client credentials (from OBP consumer registration)
oauth2.client_id=your-client-id
oauth2.redirect_uri=http://localhost:48123/callback
oauth2.client_scope=ReadAccountsDetail ReadBalances ReadTransactionsDetail

# mTLS (if required)
mtls.keyStore=/path/to/keystore.jks
mtls.trustStore=/path/to/truststore.jks
```

**Running Hola:**

```bash
# Build with Maven
mvn clean package

# Run locally
java -jar target/obp-hola-app-0.0.29-SNAPSHOT.jar

# Access at http://localhost:48123
```

**Docker Deployment:**

```bash
docker build -t obp-hola .
docker run -p 48123:48123 \
  -e OAUTH2_PUBLIC_URL=https://oauth2.example.com \
  -e OBP_BASE_URL=https://api.example.com \
  obp-hola
```

**Repository:** https://github.com/OpenBankProject/OBP-Hola

---

### 3.8 OBP-SEPA-Adapter

**Purpose:** Reference implementation for SEPA payment processing with OBP-API

**Overview:**

OBP-SEPA-Adapter is a Scala/Akka-based adapter that enables SEPA (Single Euro Payments Area) payment processing through OBP-API. It handles incoming and outgoing SEPA messages, storing transactions and transaction requests via the OBP-API.

**Key Features:**

- **SEPA Credit Transfer:** Full support for pacs.008.001.02 messages
- **Payment Returns:** Handle payment return messages (pacs.004.001.02)
- **Payment Rejections:** Process rejection messages (pacs.002.001.03)
- **Payment Recalls:** Support for recall messages (camt.056.001.01)
- **File Processing:** Generate and process SEPA XML files
- **PostgreSQL Storage:** Dedicated database for SEPA message management
- **Akka Connector Integration:** Communicates with OBP-API via Akka remote

**Supported SEPA Messages:**

**Integrated with OBP-API:**

- Credit Transfer (pacs.008.001.02)
- Payment Return (pacs.004.001.02)
- Payment Reject (pacs.002.001.03)
- Payment Recall (camt.056.001.01)
- Payment Recall Negative Answer (camt.029.001.03)

**Supported but not integrated:**

- Inquiry Claim messages (camt.027, camt.087, camt.029)
- Request Status Update (pacs.028.001.01)

**Architecture:**

```
OBP-API (Star Connector) → Akka Remote → SEPA Adapter → PostgreSQL
                                              ↓
                                         SEPA Files (in/out)
```

**Configuration:**

**OBP-API props:**

```properties
connector=star
starConnector_supported_types=mapped,akka
transactionRequests_supported_types=SANDBOX_TAN,COUNTERPARTY,SEPA,ACCOUNT_OTP,ACCOUNT,REFUND
akka_connector.hostname=127.0.0.1
akka_connector.port=2662
```

**SEPA Adapter application.conf:**

```conf
databaseConfig = {
  dataSourceClass = "org.postgresql.ds.PGSimpleDataSource"
  properties = {
    databaseName = "sepa_db"
    user = "sepa_user"
    password = "password"
  }
}

obp-api = {
  authorization = {
    direct-login-token = "YOUR_DIRECTLOGIN_TOKEN"
  }
}

sepa-adapter {
  bank-id = "THE_DEFAULT_BANK_ID"
  bank-bic = "OBPBDEB1XXX"
}
```

**Method Routing Setup:**

Create method routings to route payment methods through Akka connector:

```json
{
  "is_bank_id_exact_match": false,
  "method_name": "makePaymentv210",
  "connector_name": "akka_vDec2018",
  "bank_id_pattern": ".*",
  "parameters": []
}
```

Repeat for: `makePaymentV400`, `notifyTransactionRequest`

**Required Entitlements:**

- CanCreateHistoricalTransaction
- CanCreateAnyTransactionRequest

**Use Cases:**

- SEPA credit transfer payment processing
- Payment returns and rejections handling
- Payment recall workflows
- SEPA file generation and processing
- Euro zone payment integration

**Technology Stack:**

- Language: Scala
- Framework: Akka
- Database: PostgreSQL with Slick ORM
- Message Format: SEPA XML (ISO 20022 standard)
- Code Generation: scalaxb for XSD classes

**ISO 20022 Compliance:**

The SEPA Adapter implements ISO 20022 message standards for financial messaging:

- **pacs.008.001.02** - FIToFICustomerCreditTransfer (Credit Transfer)
- **pacs.004.001.02** - PaymentReturn (Payment Return)
- **pacs.002.001.03** - FIToFIPaymentStatusReport (Payment Reject)
- **pacs.028.001.01** - FIToFIPaymentStatusRequest (Request Status Update)
- **camt.056.001.01** - FIToFIPaymentCancellationRequest (Payment Recall)
- **camt.029.001.03** - ResolutionOfInvestigation (Recall Negative Answer)
- **camt.027.001.06** - ClaimNonReceipt (Inquiry Claim Non Receipt)
- **camt.087.001.05** - RequestToModifyPayment (Inquiry Claim Value Date Correction)
- **camt.029.001.08** - ResolutionOfInvestigation (Inquiry Responses)

ISO 20022 provides standardized XML schemas for electronic data interchange between financial institutions, ensuring interoperability across the SEPA payment network.

**Running the Adapter:**

```bash
# Setup database
psql -f src/main/scala/model/DatabaseSchema.sql

# Configure application.conf
# Edit src/main/resources/application.conf

# Run the adapter
sbt run
```

**Processing Files:**

```bash
# Generate outgoing SEPA files
sbt "runMain sepa.scheduler.ProcessOutgoingFiles"
# Files created in: src/main/scala/sepa/sct/file/out

# Process incoming SEPA files
sbt "runMain sepa.scheduler.ProcessIncomingFilesActorSystem"
```

**Repository:** https://github.com/OpenBankProject/OBP-SEPA-Adapter

---

### 3.9 OBP-Rabbit-Cats-Adapter

**Purpose:** OBP-Rabbit-Cats-Adapter is a functional, type-safe adapter that bridges OBP-API with Core Banking Systems (CBS) using RabbitMQ messaging and/or gRPC. It is built on a modern Scala stack using Cats Effect and http4s.

**Architecture:**

The adapter supports two transport mechanisms. Banks can use either or both simultaneously:

```
OBP-API ↔ RabbitMQ ↔ OBP-Rabbit-Cats-Adapter ↔ Core Banking System (REST/SOAP/etc)
OBP-API ↔ gRPC     ↔ OBP-Rabbit-Cats-Adapter ↔ Core Banking System (REST/SOAP/etc)
```

Both transports share the same `MessageProcessor` and `LocalAdapter` interface, so the bank's integration code is transport-agnostic.

**Technology Stack:**

- **Scala 2.13** with **Cats Effect 3** for purely functional, non-blocking I/O
- **fs2** and **fs2-rabbit** for functional streaming and RabbitMQ integration
- **gRPC** (io.grpc) for high-performance RPC transport
- **http4s** (Ember) for the discovery/health HTTP server
- **Circe** for type-safe JSON serialization
- **Prometheus** for metrics and monitoring
- **Redis** (optional) for message counting

**Key Design: LocalAdapter Interface**

Banks integrate by implementing a single `LocalAdapter` trait:

```scala
trait LocalAdapter {
  def name: String
  def version: String
  def handleMessage(process: String, data: JsonObject, callContext: CallContext): IO[LocalAdapterResult]
  def checkHealth(callContext: CallContext): IO[LocalAdapterResult]
  def getAdapterInfo(callContext: CallContext): IO[LocalAdapterResult]
}
```

The generic adapter code handles RabbitMQ messaging and OBP protocol concerns, while the bank-specific `LocalAdapter` implementation handles CBS communication. This separation means banks do not need to modify the generic adapter code.

**Message Flow (RabbitMQ):**

1. OBP-API publishes a request to the RabbitMQ `obp.request` queue
2. The adapter consumes the message and extracts the message type (e.g. `obp.getBank`)
3. The `LocalAdapter` implementation processes the request against the CBS
4. The response is published to the `obp.response` queue with a matching correlation ID

**Message Flow (gRPC):**

1. OBP-API calls the `ProcessObpRequest` RPC with a method name and JSON payload
2. The adapter's gRPC server receives the request and routes it through `MessageProcessor`
3. The `LocalAdapter` implementation processes the request against the CBS
4. The response is returned as a JSON payload in the gRPC response

**Supported Message Types** (via Message Docs):

- `obp.getAdapterInfo`, `obp.getBank`, `obp.getBankAccount`
- `obp.getTransaction`, `obp.getTransactions`
- `obp.checkFundsAvailable`, `obp.makePayment`
- Any additional message types defined in OBP Message Docs

**Observability:**

- Discovery web UI at configurable HTTP port (default 52345)
- Health check endpoints: `/health`, `/ready`, `/info`
- Built-in telemetry with Prometheus metrics support
- Correlation ID tracking through the full message processing pipeline

**Quick Start:**

```bash
# Start RabbitMQ
./start_rabbitmq.sh

# Build and run
./build_and_run.sh

# Access discovery UI
open http://localhost:52345
```

**gRPC Configuration:**

```bash
# Enable gRPC transport (environment variables)
GRPC_ENABLED=true
GRPC_PORT=50051  # Default port
```

When gRPC is enabled, the adapter starts a gRPC server alongside the RabbitMQ consumer. On the OBP-API side, use the `grpc_vFeb2026` connector to connect via gRPC.

**Repository:** https://github.com/OpenBankProject/OBP-Rabbit-Cats-Adapter

---

### 3.10 Connectors

**Purpose:** Connectors provide the integration layer between OBP-API and backend banking systems or data sources.

**Available Connectors:**

**Mapped (Internal)**

- Direct database connector for sandbox/development
- Stores data in OBP's own database tables
- No external system required
- Configuration: `connector=mapped`

**RabbitMQ**

- Message queue-based connector
- Supports reliable message delivery
- Configuration: `connector=rabbitmq_vOct2024`, with the RabbitMQ connection details in props

The Kafka connectors were removed in 2022 and 2025. Use RabbitMQ or gRPC for message-based integration.

**Akka Remote**

- Actor-based remote connector
- Separates API layer from data layer
- Enables distributed deployments
- Configuration: `connector=akka_vDec2018`

**gRPC**

- High-performance RPC connector using Protocol Buffers
- Uses a single `ProcessObpRequest` RPC method with JSON-serialized DTOs
- Pairs with the OBP-Rabbit-Cats-Adapter gRPC server (or any gRPC-compatible adapter)
- Low latency, suitable for high-throughput scenarios
- Configuration: `connector=grpc_vFeb2026`

**Cardano**

- Blockchain connector for Cardano network
- Enables blockchain-based banking operations
- Supports smart contract integration
- Configuration: `connector=cardano_vJun2025`

**Ethereum**

- Blockchain connector for Ethereum network
- Smart contract integration for DeFi applications
- Web3 compatibility
- Configuration: `connector=ethereum_vSept2025`

**REST/Stored Procedure**

- Direct REST API (`connector=rest_vMar2019`) or stored procedure (`connector=stored_procedure_vDec2019`) connectors
- Custom integration with existing systems
- Flexible adapter pattern

**Custom Connectors:**

- Create custom connectors by extending the `Connector` trait
- See section 11.3 for implementation details

---

### 3.11 Adapters

**Purpose:** Adapters are backend services that receive messages from OBP-API connectors and respond according to Message Doc definitions.

**Overview:**

Adapters act as the bridge between OBP-API and core banking systems:

- **Receive:** Accept messages from OBP-API via message queues (RabbitMQ), remote calls (Akka), or gRPC
- **Process:** Interact with core banking systems, databases, or other backend services
- **Respond:** Return data formatted according to Message Doc specifications

**Architecture:**

```
OBP-API (Connector) → Message Queue → Adapter → Core Banking System
                    ←              ←        ←
```

**Key Characteristics:**

- **Language Agnostic:** Adapters can be written in any programming language
- **Message Doc Compliance:** Must implement request/response formats defined in Message Docs
- **Scalability:** Multiple adapter instances can process messages concurrently
- **Flexibility:** Different adapters can serve different banking systems or functions

**Implementation:**

Adapters listen to message queues or remote calls, parse incoming messages according to Message Doc schemas, execute business logic, and return responses in the required format.

**Example Use Cases:**

- Adapter in Java connecting to legacy mainframe systems
- Adapter in Python integrating with modern REST APIs
- Adapter in Go for high-performance transaction processing
- Adapter in Scala for Akka-based distributed systems

**Testing Adapters with Connector Endpoints:**

When building an adapter, you can use the `connector.name.export.as.endpoints` props setting to expose all of a connector's internal methods as REST endpoints. This is very useful during adapter development because it allows you to call individual connector methods directly (e.g. `getBank`, `getBankAccount`) and inspect their request/response payloads without needing to go through the full API layer.

When this property is set, OBP-API serves `POST /connector/{methodName}`. The request body is the OutBound message of that method (for example `OutBoundGetBank` for `getBank`), and the response holds `inboundAdapterCallContext`, `status` and the connector's result under `data`. This lets you test each connector method in isolation.

```properties
# Export a connector's methods as REST endpoints for development/testing
# Set this to the connector name you are building an adapter for:
connector.name.export.as.endpoints=rabbitmq_vOct2024
```

**Validation rules:**
- If `connector=star`, the value must match one of the connectors listed in `starConnector_supported_types`
- If `connector=mapped`, the value can be `mapped`
- Otherwise, the value must match the `connector` props value (e.g. if `connector=rest_vMar2019`, set `connector.name.export.as.endpoints=rest_vMar2019`)

**Access control:** Calling these endpoints requires the `CanGetConnectorEndpoint` entitlement.

**Development only:** Every method of the connector can be called this way, including the ones that write data or move money, and the call skips the checks that the API endpoints make. Set `connector.name.export.as.endpoints` only on a development or test instance, never in production.

**Debugging Adapters with Connector Traces:**

Connector traces capture the full outbound (request) and inbound (response) messages for every connector call. This is invaluable when building an adapter because you can see exactly what OBP-API sent to your adapter and what it received back, making it easy to diagnose serialization issues, missing fields, or unexpected responses.

Enable connector traces with:

```properties
write_connector_trace=true
```

Each trace records:
- **correlationId** — links the trace to the originating API request
- **connectorName** — which connector was used (e.g. `rabbitmq_vOct2024`)
- **functionName** — the connector method called (e.g. `getBank`, `getBankAccount`)
- **bankId** — the bank identifier, if applicable
- **outboundMessage** — full serialized request parameters sent to the adapter
- **inboundMessage** — full serialized response received from the adapter
- **duration** — call duration in milliseconds
- **isSuccessful** — whether the call succeeded
- **userId**, **httpVerb**, **url** — context about the originating API request

Traces can be retrieved via the API:

```
GET /obp/v6.0.0/management/connector/traces
```

This endpoint supports filtering by `connector_name`, `function_name`, `correlation_id`, `bank_id`, `user_id`, `from_date`, `to_date`, and pagination with `limit` and `offset`. It requires the `CanGetConnectorTrace` entitlement.

There is also a **Connector Traces** page in **API Manager** which provides a UI for browsing and filtering connector traces.

---

### 3.12 Message Docs

**Purpose:** Message Docs define the structure and schema of messages exchanged between OBP-API connectors and backend adapters.

**Overview:**

Message Docs serve as API contracts for connector-adapter communication, specifying:

- Request message format and required fields
- Response message format and data structure
- Field types and validation rules
- Example messages for testing

**Key Features:**

- **Dynamic Definition:** Message Docs can be created dynamically via API without code changes
- **Version Control:** Different connector versions can have different message formats
- **Documentation:** Auto-generated documentation for adapter developers
- **Validation:** Ensures message compatibility between connectors and adapters

**Available Message Docs:**

Message Docs are available for the connectors that send messages to an adapter, including RabbitMQ, Akka, REST and gRPC. Each connector version has its own set of message definitions.

**Example:** [RabbitMQ Message Docs](https://apiexplorer-ii-sandbox.openbankproject.com/message-docs/rabbitmq_vOct2024)

**Message Docs Endpoints:**

Three endpoint formats are available for retrieving Message Docs:

| Version | Endpoint | Format |
|---------|----------|--------|
| v2.2.0+ | `GET /obp/v6.0.0/message-docs/CONNECTOR` | JSON examples |
| v3.1.0+ | `GET /obp/v6.0.0/message-docs/CONNECTOR/swagger2.0` | Swagger 2.0 |
| v6.0.0+ | `GET /obp/v6.0.0/message-docs/CONNECTOR/json-schema` | JSON Schema (draft-07) |

**JSON Schema Message Docs (v6.0.0):**

The `json-schema` endpoint returns machine-readable JSON Schema (draft-07) documents for each connector. This is the recommended format for building adapters as it provides:

- **Full type information** with required vs optional fields explicitly marked
- **Nested type definitions** fully resolved in a `definitions` section
- **Library-agnostic** format that works with any JSON library (Circe, Jackson, Play JSON, etc.)
- **Code generation ready** - generate adapter types in 15+ languages using tools such as quicktype
- **AI-friendly** structured format suitable for automated adapter generation

```bash
# Get JSON Schema for RabbitMQ connector
GET /obp/v6.0.0/message-docs/rabbitmq_vOct2024/json-schema

# Other supported connectors
GET /obp/v6.0.0/message-docs/rest_vMar2019/json-schema
GET /obp/v6.0.0/message-docs/akka_vDec2018/json-schema
```

Each message in the schema includes `outbound_schema` (OBP-API to Adapter request) and `inbound_schema` (Adapter to OBP-API response) with full type definitions.

**Configuration:**

```properties
# Enable message doc endpoints
connector=rabbitmq_vOct2024
```

**Related Roles:**

- CanCreateDynamicMessageDoc
- CanGetDynamicMessageDoc
- CanGetAllDynamicMessageDocs
- CanUpdateDynamicMessageDoc
- CanDeleteDynamicMessageDoc

---

### 3.13 OBP-MCP (Model Context Protocol Server)

**Purpose:** OBP-MCP is an MCP (Model Context Protocol) server that enables AI assistants (such as Claude, ChatGPT, and other LLM-based tools) to discover, explore, and interact with the 600+ OBP API endpoints and 800+ glossary terms.

**Overview:**

The server exposes the entire OBP API surface as MCP tools, allowing AI assistants to look up endpoints by category, retrieve full OpenAPI schemas, execute API calls, and access banking terminology - all through the standardised Model Context Protocol.

**Technology Stack:**

- **Python 3.12+** with **FastMCP** (MCP server framework)
- **Uvicorn/Starlette** for HTTP transport
- **Streamable HTTP** MCP transport protocol

**Architecture: Hybrid Tag-Based Routing**

Rather than using RAG (Retrieval Augmented Generation) with vector databases, OBP-MCP uses a lightweight tag-based discovery model:

1. AI assistant identifies relevant categories (e.g. Account, Transaction, Bank)
2. `list_endpoints_by_tag()` returns lightweight endpoint summaries
3. AI selects the specific endpoint needed
4. `get_endpoint_schema()` fetches the full OpenAPI schema on demand
5. `call_obp_api()` executes the request

This approach is cost-efficient (minimal token usage), fast, and requires no vector database infrastructure.

**MCP Tools:**

| Tool | Description |
|------|-------------|
| `list_endpoints_by_tag` | Filter 600+ endpoints by category tags |
| `get_endpoint_schema` | Fetch full OpenAPI schema for a specific endpoint |
| `call_obp_api` | Execute an API request to OBP |
| `list_glossary_terms` | Search 800+ OBP glossary terms |
| `get_glossary_term` | Fetch complete definition for a term |

**Data Management:**

- On startup, fetches the OBP Swagger specification and glossary
- Generates lightweight index files for efficient lookup
- Automatic change detection via hash comparison; re-indexes when OBP data changes
- Lazy-loads full schemas on demand to minimise memory usage

**Authentication:**

Supports multiple OAuth 2.0/OIDC providers:

- **Keycloak** integration
- **OBP-OIDC** native integration
- Unauthenticated mode for development

**Client Integration:**

OBP-MCP integrates with AI development tools including Claude Code, VS Code (Copilot), and Zed.

**Quick Start:**

```bash
# Install UV package manager (if needed)
curl -LsSf https://astral.sh/uv/install.sh | sh

# Configure
cp .env.example .env
# Edit .env with OBP_BASE_URL and OBP_API_VERSION

# Generate indexes
uv run python scripts/generate_endpoint_index.py
uv run python scripts/generate_glossary_index.py

# Run server
./run_server.sh
```

The server starts at `http://localhost:9100` with the MCP endpoint at `/mcp`.

**Repository:** https://github.com/OpenBankProject/OBP-MCP

### 3.14 OBP-Sentinel

OBP-Sentinel, or Senti for short, is sold as **OBP Senti**, and as **TESOBE Senti** for systems that do not use OBP. See https://senti.tesobe.com.

**Purpose:** Watches running OBP-API instances, and the apps around them (API Explorer II, API Manager, the Portal, OBP-OIDC), works out what is actually going wrong or getting slower, and suggests the few improvements that matter most.

**How it works:**

- Every few minutes it reads each instance with its own application token, as a Platform App: the log cache, API Metrics, Telemetry and the status endpoints.
- Watching is plain code. Only the analysis, the review of source code and the questions a person asks about a finding use an AI model, each with a spending limit.

See the Glossary item OBP-Sentinel.

### 3.15 OBP Bank Node

**Purpose:** A standard component that runs inside a bank's own network and connects its core banking system to an OBP-API instance run by a platform operator, without the bank running any OBP infrastructure itself.

**Key Features:**

- One self-contained service, typically a Docker container
- Every network connection is outbound from the bank's network; no inbound ports are opened to the internet
- Presents a small local interface to the core banking system
- Calls OBP-API as a client, acting as itself as a Platform App with its own token, unlike a South Side Adapter, which OBP calls

See the Glossary items OBP Bank Node, Connector and Adapter.

### 3.16 OBP Cohort

**Purpose:** Runs startup programmes for incubators, accelerators, banks, regulators and innovation hubs, from the call for applications to graduation, in English and Arabic.

**Key Features:**

- Public calls with application forms, saved drafts and eligibility checks
- Reviews against a weighted rubric, with conflicts of interest declared first, and a ranked shortlist
- Milestones, sessions, attendance and surveys for each startup, and stage gates before graduation
- Each startup is a team, an OBP Organisation, so every member sees the programme and the team answers each survey once
- A Platform App in the OBP-Frontend repository (`apps/cohort`), keeping its records in OBP-API as Dynamic Entities

See https://cohort.tesobe.com and the Glossary item OBP Cohort.

### 3.17 Conformator

**Purpose:** Lets a regulator test the open banking APIs of the banks, payment service providers and third-party providers it supervises against the agreed standard, review the results and issue conformance reports.

**Key Features:**

- Requirements, and the tests that check them, kept in versioned suites; a suite can come from a standard OBP implements or from an OpenAPI document
- Each participant has a space of its own and runs the suites against its own non-production systems
- Each participant has an OBP Organisation; its admins manage their own people, and Conformator keeps their Roles in the participant's space in line with its members
- Participants submit results with evidence; reviewers assess them, and a separate approver decides
- Approval issues a report signed with Ed25519, which anyone can check by its reference
- Two Platform Apps in the OBP-Frontend repository: the web app (`apps/conformator`) and the runner that carries out the tests (`apps/conformator-runner`)

See the Glossary item Conformator.

### 3.18 OBP-Stripe

**Purpose:** Takes card payments for API Product Subscriptions through Stripe, and keeps each subscription's status in OBP-API in step with Stripe.

**Key Features:**

- OBP-API is the source of truth for prices: OBP-Stripe keeps a monthly Stripe Price for each API Product whose `BILLING_SYSTEM` attribute is `stripe`
- The Portal sends a developer to OBP-Stripe to pay. It checks that they may act for the Consumer, then starts a Stripe Checkout
- Stripe webhooks, and a check every 5 minutes, set the subscription to `active`, `past_due`, `suspended` or `cancelled`. OBP-API grants and removes access on each status; OBP-Stripe never grants a Role itself
- A Platform App written in Go, with its own token, ready for Docker and Kubernetes

See the Glossary items OBP-Stripe and API Product Subscription.

---

## 4. Standards Compliance

### 4.1 Berlin Group NextGenPSD2

**Overview:** European PSD2 XS2A standard for payment services

**Supported Features:**

- Account Information Service (AIS)
- Payment Initiation Service (PIS)
- Confirmation of Funds (CoF)
- Strong Customer Authentication (SCA)
- Consent management

**API Version Support:**

- Berlin Group 1.3

**Key Endpoints:**

```
POST /v1/consents
GET /v1/accounts
GET /v1/accounts/{account-id}/transactions
POST /v1/payments/sepa-credit-transfers
GET /v1/funds-confirmations
```

**Implementation Notes:**

- Consent-based access model
- OAuth2/OIDC for authentication
- TPP certificate validation
- Transaction signing support

### 4.2 UK Open Banking

**Overview:** UK's Open Banking standard (Versions 3.1 and 4.0.1)

**Supported Features:**

- Account and Transaction API
- Payment Initiation API
- Confirmation of Funds API
- Event Notification API
- Variable Recurring Payments (VRP) - See [use_cases.md](use_cases.md#1-variable-recurring-payments-vrp) for details

**API Versions:** UK 3.1 and UK 4.0.1. Version 4.0.1 adds consent authorisation with SCA, re-authentication of a consent, and the `x-fapi-interaction-id` header on every response.

**Security Profile:**

- FAPI compliance
- OBIE Directory integration
- Qualified certificates (eIDAS)
- MTLS support

**Key Endpoints:**

```
GET /open-banking/v3.1/aisp/accounts
GET /open-banking/v3.1/aisp/transactions
POST /open-banking/v3.1/pisp/domestic-payments
POST /open-banking/v3.1/cbpii/funds-confirmation-consents
```

### 4.3 Open Bank Project Standard

**Overview:** OBP's native API standard with extensive banking operations

**Current Version:** v7.0.0

**Key Features:**

- 1000+ endpoints
- Multi-bank support
- Extended customer data
- Consent management
- Product management
- Webhook support
- Dynamic entity/endpoint creation

**Versioning:**

- v1.2.1, v1.3.0, v1.4.0, v2.0.0 (DEPRECATED)
- v2.1.0, v2.2.0, v3.0.0, v3.1.0, v4.0.0, v5.0.0 (DEPRECATED): call v5.1.0 or newer
- v5.1.0 (STABLE)
- v6.0.0 (DRAFT) - Mandates, Maker/Checker, gRPC connector, new User endpoints
- v7.0.0 (BLEEDING-EDGE) - Files, asset registry, Platform Apps, Consumer Account Access, Groups, Tenants, Organisations, API Product Subscriptions, Domain APIs, Dynamic Entity webhooks, retention policies, Telemetry, utility payments and payment promises

**Key Endpoint Categories:**

- Account Management
- Transaction Operations
- Customer Management
- Consent Management
- Product & Card Management
- KYC/AML Operations
- Webhook Management
- Dynamic Resources

### 4.4 Regulatory Compliance

- GDPR (EU data protection)
- PSD2 (EU payment services)
- FAPI (Financial-grade API security)
- eIDAS (Electronic identification)

---

## 5. Installation and Configuration

### 5.1 Prerequisites

**Software Requirements:**

- Java: OpenJDK 25 (pinned; older JDKs are rejected by the build)
- Maven: 3.6+
- Node.js: 18+ (for frontend components)
- PostgreSQL: 12+ (production)
- Redis: 6+ (for rate limiting and sessions)
- Docker: 20+ (optional, for containerized deployment)

**Hardware Requirements (Minimum):**

- CPU: 2 cores
- RAM: 8GB
- Disk: 50GB
- Network: 100 Mbps

**Hardware Requirements (Production):**

- CPU: 8+ cores
- RAM: 16GB+
- Disk: 200GB+ SSD
- Network: 1 Gbps

### 5.2 OBP-API Installation

#### 5.2.1 Installing JDK

**Using sdkman (Recommended):**

```bash
curl -s "https://get.sdkman.io" | bash
source "$HOME/.sdkman/bin/sdkman-init.sh"
sdk env install  # Uses .sdkmanrc in project
```

**Manual Installation:**

```bash
# Ubuntu/Debian
sudo apt update
sudo apt install openjdk-11-jdk

# Verify
java -version
```

#### 5.2.2 Clone and Build

```bash
# Clone repository
git clone https://github.com/OpenBankProject/OBP-API.git
cd OBP-API

# Create configuration
mkdir -p obp-api/src/main/resources/props
cp obp-api/src/main/resources/props/sample.props.template \
   obp-api/src/main/resources/props/default.props

# Edit configuration
nano obp-api/src/main/resources/props/default.props

# Build
mvn install -pl .,obp-commons -DskipTests
mvn package -pl obp-api -DskipTests

# Run (executable fat JAR)
java -cp "obp-api/target/obp-api.jar:obp-api/target/lib/*" bootstrap.http4s.Http4sServer
```

**Alternative with increased stack size:**

```bash
export MAVEN_OPTS="-Xss128m"
mvn install -pl .,obp-commons -DskipTests && mvn package -pl obp-api -DskipTests
java -Xss128m -cp "obp-api/target/obp-api.jar:obp-api/target/lib/*" bootstrap.http4s.Http4sServer
```

**The `--add-opens` flags (required on the pinned JDK 25, as on any Java 11+):**

```bash
mkdir -p .mvn
cat > .mvn/jvm.config << 'EOF'
--add-opens java.base/java.lang=ALL-UNNAMED
--add-opens java.base/java.lang.reflect=ALL-UNNAMED
--add-opens java.base/java.security=ALL-UNNAMED
--add-opens java.base/java.util.jar=ALL-UNNAMED
--add-opens java.base/sun.nio.ch=ALL-UNNAMED
--add-opens java.base/java.nio=ALL-UNNAMED
--add-opens java.base/java.net=ALL-UNNAMED
--add-opens java.base/java.io=ALL-UNNAMED
EOF
```

#### 5.2.3 Database Setup

**PostgreSQL Installation:**

```bash
# Ubuntu/Debian
sudo apt install postgresql postgresql-contrib

# macOS
brew install postgresql
brew services start postgresql
```

**Database Configuration:**

```sql
-- Connect to PostgreSQL
psql postgres

-- Create database
CREATE DATABASE obpdb;

-- Create user
CREATE USER obp WITH PASSWORD 'your-secure-password';

-- Grant privileges
GRANT ALL PRIVILEGES ON DATABASE obpdb TO obp;

-- For PostgreSQL 16+
\c obpdb;
GRANT USAGE ON SCHEMA public TO obp;
GRANT CREATE ON SCHEMA public TO obp;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO obp;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO obp;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO obp;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO obp;
```

**Props Configuration:**

```properties
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://localhost:5432/obpdb?user=obp&password=your-secure-password
```

**PostgreSQL with SSL:**

```properties
db.url=jdbc:postgresql://localhost:5432/obpdb?user=obp&password=xxx&ssl=true

# In postgresql.conf
ssl = on
ssl_cert_file = '/etc/ssl/certs/server.crt'
ssl_key_file = '/etc/ssl/private/server.key'

# In pg_hba.conf
hostssl all all 0.0.0.0/0 md5
```

**H2 Database (Development):**

```properties
db.driver=org.h2.Driver
db.url=jdbc:h2:./obp_api.db;DB_CLOSE_ON_EXIT=FALSE
```

#### 5.2.4 Redis Setup

```bash
# Ubuntu/Debian
sudo apt install redis-server
sudo systemctl start redis-server
sudo systemctl enable redis-server

# macOS
brew install redis
brew services start redis

# Verify
redis-cli ping  # Should return PONG
```

**Props Configuration:**

```properties
use_consumer_limits=true
cache.redis.url=127.0.0.1
cache.redis.port=6379
```

### 5.3 Production Deployment

#### 5.3.1 HTTP4S Standalone Deployment

OBP-API runs as a standalone HTTP4S server packaged as an executable fat JAR. No external application server (e.g. Jetty, Tomcat) is required.

**Build the fat JAR:**

```bash
mvn clean package -pl obp-api -am -DskipTests
# Output: obp-api/target/obp-api.jar
```

**Run:**

```bash
java -Drun.mode=production \
  -Xmx768m \
  -jar obp-api/target/obp-api.jar
```

**Systemd Service (recommended for production):**

```ini
[Unit]
Description=OBP-API Server
After=network.target postgresql.service redis.service

[Service]
Type=simple
User=obp
ExecStart=/usr/bin/java -Drun.mode=production -Xmx768m -cp "/opt/obp/obp-api.jar:/opt/obp/lib/*" bootstrap.http4s.Http4sServer
Restart=always

[Install]
WantedBy=multi-user.target
```

#### 5.3.2 Production Props Configuration

**Create `production.default.props`:**

```properties
# Server Mode
server_mode=apis
run.mode=production

# Database
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://db-server:5432/obpdb?user=obp&password=xxx&ssl=true

# Connector
connector=mapped

# Redis
cache.redis.url=redis-server
cache.redis.port=6379

# Rate Limiting
use_consumer_limits=true
user_consumer_limit_anonymous_access=100

# OAuth2/OIDC
allow_oauth2_login=true
oauth2.jwk_set.url=https://keycloak.yourdomain.com/realms/obp/protocol/openid-connect/certs

# Security
webui_override_style_sheet=/path/to/custom.css

# Admin (use temporarily for bootstrap only)
# super_admin_user_ids=bootstrap-admin-uuid
```

#### 5.3.3 SSL/HTTPS Configuration

**Nginx Reverse Proxy (recommended):**

```nginx
server {
    listen 443 ssl http2;
    server_name api.yourdomain.com;

    ssl_certificate /etc/ssl/certs/yourdomain.crt;
    ssl_certificate_key /etc/ssl/private/yourdomain.key;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_ciphers HIGH:!aNULL:!MD5;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_buffering off;
    }
}
```

#### 5.3.4 Docker Deployment

**OBP-API Docker:**

```bash
# Pull image
docker pull openbankproject/obp-api

# Run with environment variables
docker run -d \
  --name obp-api \
  -p 8080:8080 \
  -e OBP_DB_DRIVER=org.postgresql.Driver \
  -e OBP_DB_URL=jdbc:postgresql://postgres:5432/obpdb \
  -e OBP_CONNECTOR=mapped \
  -e OBP_CACHE_REDIS_URL=redis \
  openbankproject/obp-api
```

**Docker Compose:**

```yaml
version: "3.8"

services:
  obp-api:
    image: openbankproject/obp-api
    ports:
      - "8080:8080"
    environment:
      - OBP_DB_DRIVER=org.postgresql.Driver
      - OBP_DB_URL=jdbc:postgresql://postgres:5432/obpdb
      - OBP_CONNECTOR=mapped
      - OBP_CACHE_REDIS_URL=redis
    depends_on:
      - postgres
      - redis
    networks:
      - obp-network

  postgres:
    image: postgres:13
    environment:
      - POSTGRES_DB=obpdb
      - POSTGRES_USER=obp
      - POSTGRES_PASSWORD=obp_password
    volumes:
      - postgres-data:/var/lib/postgresql/data
    networks:
      - obp-network

  redis:
    image: redis:6-alpine
    networks:
      - obp-network

volumes:
  postgres-data:

networks:
  obp-network:
```

### 5.4 Endpoint and Version Filtering

OBP-API provides powerful configuration options to control which API versions and endpoints are available on a particular instance. This enables different deployment scenarios such as dedicated management instances, API standard-specific instances (Berlin Group, UK Open Banking, etc.), or restricted public-facing APIs.

#### 5.4.1 Configuration Properties

**Version Control:**

```properties
# Blacklist: Disable specific API versions (high priority)
# Versions listed here will NOT be available
api_disabled_versions=[OBPv3.0.0,BGv1.3]

# Whitelist: Enable only specific API versions
# If empty, all versions (except disabled) are available
# If populated, ONLY these versions will be available
api_enabled_versions=[OBPv5.1.0,BGv1.3]
```

**Endpoint Control:**

```properties
# Blacklist: Disable specific endpoints (high priority)
# Use the operationId format: VersionPrefix-endpointName
api_disabled_endpoints=[OBPv4.0.0-deleteBank,OBPv5.1.0-deleteUser]

# Whitelist: Enable only specific endpoints
# If empty, all endpoints (except disabled) are available
# If populated, ONLY these endpoints will be available
api_enabled_endpoints=[OBPv5.1.0-getBanks,OBPv5.1.0-getBank]
```

**Important Notes:**

- Disabled endpoints (blacklist) take priority over enabled endpoints (whitelist)
- Root endpoints and documentation endpoints (Resource Docs, Swagger) cannot be disabled
- Version format matches ApiVersion enumeration (e.g., `OBPv5.1.0`, `BGv1.3`, `UKv3.1`)
- Endpoint format: `{VersionPrefix}-{operationId}` (e.g., `OBPv5.1.0-getBanks`)

#### 5.4.2 Finding Endpoint Operation IDs

**Method 1: Using API Explorer II**

Navigate to any endpoint in API Explorer II and check the `operationId` field in the endpoint documentation.

**Method 2: Using Resource Docs API**

```bash
# Get all resource docs
curl https://api.example.com/obp/v5.1.0/resource-docs/v5.1.0/obp

# Filter by tag
curl https://api.example.com/obp/v5.1.0/resource-docs/v5.1.0/obp?tags=Account

# Extract operation IDs with jq
curl -s https://api.example.com/obp/v5.1.0/resource-docs/v5.1.0/obp | \
  jq -r '.resource_docs[].operation_id'
```

**Method 3: Check Source Code**

Operation IDs are defined in the API implementation files (e.g., `Http4s510.scala`):

```scala
lazy val getBanks: OBPEndpoint = {
  case "banks" :: Nil JsonGet _ => {
    // operationId will be: OBPv5.1.0-getBanks
  }
}
```

#### 5.4.3 Deployment Scenario: Management Instance

This configuration creates a dedicated instance serving **only** management and administrative endpoints.

**Purpose:**

- Restrict access to sensitive administrative operations
- Deploy behind additional security layers
- Separate administrative traffic from public API traffic

**Configuration:**

```properties
# File: obp-api/src/main/resources/props/default.props

# Enable only OBP versions with management endpoints
api_enabled_versions=[OBPv5.1.0,OBPv4.0.0,OBPv3.1.0]
api_disabled_versions=[]

# Enable only management-related endpoints
api_enabled_endpoints=[
  OBPv5.1.0-getConsumers,
  OBPv5.1.0-getConsumer,
  OBPv5.1.0-createConsumer,
  OBPv5.1.0-updateConsumerRedirectUrl,
  OBPv5.1.0-enableDisableConsumers,
  OBPv5.1.0-deleteConsumer,
  OBPv6.0.0-getActiveRateLimitsAtDate,
  OBPv6.0.0-updateRateLimits,
  OBPv5.1.0-getMetrics,
  OBPv5.1.0-getAggregateMetrics,
  OBPv5.1.0-getTopAPIs,
  OBPv5.1.0-getMetricsTopConsumers,
  OBPv5.1.0-getConnectorMetrics,
  OBPv5.1.0-getMethodRoutings,
  OBPv5.1.0-createMethodRouting,
  OBPv5.1.0-updateMethodRouting,
  OBPv5.1.0-deleteMethodRouting,
  OBPv6.0.0-createDynamicEndpoint,
  OBPv6.0.0-updateDynamicEndpointHost,
  OBPv6.0.0-getDynamicEndpoint,
  OBPv6.0.0-getDynamicEndpoints,
  OBPv6.0.0-deleteDynamicEndpoint,
  OBPv6.0.0-createBankLevelDynamicEndpoint,
  OBPv6.0.0-updateBankLevelDynamicEndpointHost,
  OBPv6.0.0-getBankLevelDynamicEndpoint,
  OBPv6.0.0-getBankLevelDynamicEndpoints,
  OBPv6.0.0-deleteBankLevelDynamicEndpoint,
  OBPv5.1.0-getAccountWebhooks,
  OBPv5.1.0-createAccountWebhook,
  OBPv5.1.0-updateAccountWebhook,
  OBPv5.1.0-deleteAccountWebhook
]
api_disabled_endpoints=[]

# Additional security settings for management instance
server_mode=apis
api_hostname=admin-api.example.com

# Restrict to internal network via firewall or IP whitelist
# (configured at infrastructure level)
```

**Docker Compose Example:**

```yaml
version: "3.8"

services:
  obp-api-management:
    image: openbankproject/obp-api
    container_name: obp-api-management
    ports:
      - "8081:8080" # Different port for management
    environment:
      - OBP_API_ENABLED_VERSIONS=[OBPv5.1.0,OBPv4.0.0]
      - OBP_API_ENABLED_ENDPOINTS=[OBPv5.1.0-getConsumers,OBPv5.1.0-getMetrics,...]
      - OBP_SERVER_MODE=apis
      - OBP_API_HOSTNAME=admin-api.example.com
      - OBP_DB_URL=jdbc:postgresql://postgres:5432/obpdb
    networks:
      - internal-network
    depends_on:
      - postgres
    restart: unless-stopped
```

**Access Pattern:**

```bash
# Only management endpoints are available
curl https://admin-api.example.com/obp/v5.1.0/management/consumers
# [SUCCESS]

curl https://admin-api.example.com/obp/v5.1.0/banks
# [FAIL] 404 Not Found - Endpoint not enabled on this instance
```

#### 5.4.4 Deployment Scenario: Berlin Group Instance

This configuration creates an instance serving **only** Berlin Group (NextGenPSD2) endpoints.

**Purpose:**

- Comply with PSD2/XS2A requirements
- Serve only standardized Berlin Group API
- Simplify compliance audits and documentation

**Configuration:**

```properties
# File: obp-api/src/main/resources/props/default.props

# Enable only Berlin Group version
api_enabled_versions=[BGv1.3]
api_disabled_versions=[]

# Option 1: Enable all Berlin Group endpoints (leave whitelist empty)
api_enabled_endpoints=[]
# Optionally disable specific BG endpoints
api_disabled_endpoints=[]

# Option 2: Explicitly whitelist Berlin Group endpoints
api_enabled_endpoints=[
  BGv1.3-createConsent,
  BGv1.3-getConsentInformation,
  BGv1.3-deleteConsent,
  BGv1.3-getConsentStatus,
  BGv1.3-getConsentAuthorisation,
  BGv1.3-startConsentAuthorisation,
  BGv1.3-updateConsentsPsuData,
  BGv1.3-getAccountList,
  BGv1.3-readAccountDetails,
  BGv1.3-getTransactionList,
  BGv1.3-getTransactionDetails,
  BGv1.3-getBalances,
  BGv1.3-getCardAccountList,
  BGv1.3-getCardAccountDetails,
  BGv1.3-getCardAccountBalances,
  BGv1.3-getCardAccountTransactionList,
  BGv1.3-initiatePayment,
  BGv1.3-getPaymentInformation,
  BGv1.3-getPaymentInitiationStatus,
  BGv1.3-getPaymentInitiationAuthorisation,
  BGv1.3-startPaymentAuthorisation,
  BGv1.3-updatePaymentPsuData,
  BGv1.3-getPaymentInitiationCancellationAuthorisationInformation,
  BGv1.3-startPaymentInitiationCancellationAuthorisation,
  BGv1.3-cancelPayment,
  BGv1.3-getConfirmationOfFunds
]
api_disabled_endpoints=[]

# Berlin Group specific configuration
berlin_group_version_1_canonical_path=berlin-group/v1.3

# Set base URL for Berlin Group endpoints
api_hostname=psd2-api.example.com

# Server mode
server_mode=apis
```

**Berlin Group Endpoint Structure:**

Berlin Group endpoints follow the PSD2 specification structure:

- **Account Information Service (AIS):**
  - `/berlin-group/v1.3/accounts`
  - `/berlin-group/v1.3/accounts/{account-id}/transactions`
  - `/berlin-group/v1.3/accounts/{account-id}/balances`
  - `/berlin-group/v1.3/consents`

- **Payment Initiation Service (PIS):**
  - `/berlin-group/v1.3/payments/{payment-product}/{payment-id}`
  - `/berlin-group/v1.3/bulk-payments/{payment-product}`
  - `/berlin-group/v1.3/periodic-payments/{payment-product}`

- **Confirmation of Funds Service (PIIS):**
  - `/berlin-group/v1.3/funds-confirmations`

**Docker Compose Example:**

```yaml
version: "3.8"

services:
  obp-api-berlin-group:
    image: openbankproject/obp-api
    container_name: obp-api-berlin-group
    ports:
      - "8082:8080" # Berlin Group instance
    environment:
      - OBP_API_ENABLED_VERSIONS=[BGv1.3]
      - OBP_API_DISABLED_VERSIONS=[]
      - OBP_API_ENABLED_ENDPOINTS=[] # All BG endpoints
      - OBP_BERLIN_GROUP_VERSION_1_CANONICAL_PATH=berlin-group/v1.3
      - OBP_API_HOSTNAME=psd2-api.example.com
      - OBP_SERVER_MODE=apis
      - OBP_DB_URL=jdbc:postgresql://postgres:5432/obpdb
    networks:
      - public-network
    depends_on:
      - postgres
    restart: unless-stopped
```

**Access Pattern:**

```bash
# Berlin Group endpoints are available
curl https://psd2-api.example.com/berlin-group/v1.3/accounts
# [SUCCESS]

curl https://psd2-api.example.com/obp/v5.1.0/banks
# [FAIL] 404 Not Found - OBP versions not enabled on this instance
```

#### 5.4.5 Multi-Instance Architecture

Combining different instance types for optimal deployment:

```
                           ┌─────────────────┐
                           │  Load Balancer  │
                           └────────┬────────┘
                                    │
                 ┌──────────────────┼──────────────────┐
                 │                  │                  │
         ┌───────▼────────┐ ┌──────▼───────┐ ┌───────▼────────┐
         │  Management    │ │ Berlin Group │ │   Public API   │
         │   Instance     │ │   Instance   │ │    Instance    │
         │                │ │              │ │                │
         │ Port: 8081     │ │ Port: 8082   │ │  Port: 8080    │
         │ Internal Only  │ │ PSD2/XS2A    │ │  OBP Standard  │
         └────────────────┘ └──────────────┘ └────────────────┘
                 │                  │                  │
                 └──────────────────┼──────────────────┘
                                    │
                           ┌────────▼────────┐
                           │   PostgreSQL    │
                           │   (Shared DB)   │
                           └─────────────────┘
```

**Nginx Configuration Example:**

```nginx
# Management instance - internal only
upstream obp_management {
    server 127.0.0.1:8081;
}

# Berlin Group instance - public
upstream obp_berlin_group {
    server 127.0.0.1:8082;
}

# Public API instance
upstream obp_public {
    server 127.0.0.1:8080;
}

# Management - internal network only
server {
    listen 443 ssl;
    server_name admin-api.example.com;

    # Restrict to internal IPs
    allow 10.0.0.0/8;
    allow 172.16.0.0/12;
    deny all;

    ssl_certificate /etc/ssl/certs/admin-cert.pem;
    ssl_certificate_key /etc/ssl/private/admin-key.pem;

    location / {
        proxy_pass http://obp_management;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}

# Berlin Group - public with stricter security
server {
    listen 443 ssl;
    server_name psd2-api.example.com;

    ssl_certificate /etc/ssl/certs/psd2-cert.pem;
    ssl_certificate_key /etc/ssl/private/psd2-key.pem;

    # Berlin Group specific paths
    location /berlin-group/ {
        proxy_pass http://obp_berlin_group;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;

        # Additional PSD2 headers
        proxy_set_header X-Request-ID $request_id;
        proxy_set_header PSU-IP-Address $remote_addr;
    }
}

# Public API
server {
    listen 443 ssl;
    server_name api.example.com;

    ssl_certificate /etc/ssl/certs/api-cert.pem;
    ssl_certificate_key /etc/ssl/private/api-key.pem;

    location / {
        proxy_pass http://obp_public;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}
```

#### 5.4.6 Verification and Testing

**Verify Enabled Versions:**

```bash
# Check available versions
curl https://api.example.com/obp/v5.1.0/api/versions

# Response shows only enabled versions
{
  "versions": [
    {
      "version": "v5.1.0",
      "status": "STABLE"
    }
  ]
}
```

**Verify Enabled Endpoints:**

```bash
# List all resource docs (only enabled endpoints appear)
curl https://api.example.com/obp/v5.1.0/resource-docs/v5.1.0/obp

# Test specific endpoint
curl https://api.example.com/obp/v5.1.0/banks
# Returns 404 if disabled, or data if enabled
```

**Check Swagger Documentation:**

```bash
# Swagger only shows enabled endpoints
curl https://api.example.com/obp/v5.1.0/resource-docs/v5.1.0/swagger
```

**Testing Script:**

```bash
#!/bin/bash
# test-endpoint-config.sh

API_HOST="https://api.example.com"
VERSION="v5.1.0"

echo "Testing Management Endpoints..."
curl -s "${API_HOST}/obp/${VERSION}/management/consumers" | \
  jq -r '.code // "[OK] Enabled"'

echo "Testing Public Endpoints..."
curl -s "${API_HOST}/obp/${VERSION}/banks" | \
  jq -r '.code // "[OK] Enabled"'

echo "Testing Berlin Group Endpoints..."
curl -s "${API_HOST}/berlin-group/v1.3/accounts" | \
  jq -r '.code // "[OK] Enabled"'
```

#### 5.4.7 Best Practices

1. **Principle of Least Privilege:**
   - Enable only the endpoints needed for each instance's purpose
   - Use whitelisting (enabled list) rather than blacklisting when possible

2. **Documentation:**
   - Document which endpoints are enabled on each instance
   - Maintain separate Swagger/Resource Docs per instance type

3. **Security Layers:**
   - Combine endpoint filtering with network-level restrictions
   - Use different domains for different instance types
   - Apply appropriate authentication requirements per instance

4. **Testing:**
   - Test endpoint configurations in non-production environments first
   - Verify both positive (enabled) and negative (disabled) cases
   - Check that documentation endpoints remain accessible

5. **Monitoring:**
   - Monitor 404 errors to identify misconfigured clients
   - Track usage patterns per instance type
   - Alert on unexpected endpoint access attempts

6. **Version Management:**
   - When enabling new API versions, test thoroughly
   - Consider gradual rollout of new versions
   - Maintain backward compatibility where possible

---

## 6. Migration Scripts and Migration Script Logs

### 6.1 Overview

Migration scripts in OBP-API are used to perform database schema changes, data migrations, and other one-time operations that need to be executed when upgrading the system. The migration system ensures that each migration runs only once and tracks its execution status in the `migrationscriptlog` table.

### 6.2 Migration Script Log Table

All migration executions are tracked in the **`migrationscriptlog`** database table, which contains:

| Field                  | Type          | Description                                       |
| ---------------------- | ------------- | ------------------------------------------------- |
| `migrationscriptlogid` | UUID          | Unique identifier for the log entry               |
| `name`                 | String (100)  | Name of the migration script                      |
| `commitid`             | String (100)  | Git commit ID associated with the migration       |
| `issuccessful`         | Boolean       | Indicates if the migration completed successfully |
| `startdate`            | Long          | Timestamp when the migration started              |
| `enddate`              | Long          | Timestamp when the migration ended                |
| `remark`               | String (1024) | Comments or error messages about the migration    |

The table has a unique index on `(name, issuccessful)` to prevent duplicate successful executions of the same migration.

### 6.3 Configuration Properties

Migration scripts are **disabled by default** and must be explicitly enabled via configuration properties.

#### Required Property

```properties
# Enable migration script execution (default: false)
migration_scripts.execute=true

# Alternative property name (alias)
migration_scripts.enabled=true
```

#### Optional Properties

**Option 1: Execute All Migrations**

```properties
migration_scripts.execute=true
migration_scripts.execute_all=true
```

**Option 2: Execute Specific Migrations**

```properties
migration_scripts.execute=true
list_of_migration_scripts_to_execute=populateTableViewDefinition,populateTableAccountAccess,alterColumnUrlLength
```

### 6.4 How Migration Scripts Work

The migration system follows this workflow:

1. **Check if migrations are enabled**: The system checks if `migration_scripts.execute` or `migration_scripts.enabled` is set to `true`
2. **Determine which migrations to run**:
   - If `migration_scripts.execute_all=true`, all migrations are candidates
   - Otherwise, only migrations listed in `list_of_migration_scripts_to_execute` are candidates
3. **Check execution history**: The system queries the `migrationscriptlog` table to see if the migration has already been successfully executed
4. **Execute if needed**: If the migration is enabled and hasn't been successfully executed, it runs
5. **Log the result**: Success or failure is recorded in the `migrationscriptlog` table with execution details

### 6.5 Common Migration Scripts

Example migration scripts available in OBP-API include:

- `populateTableViewDefinition` - Populates the view definition table
- `populateTableAccountAccess` - Migrates data to the account access table
- `alterColumnUrlLength` - Adjusts URL column length in metrics table
- `alterColumnCorrelationidLength` - Adjusts correlation ID column length
- `alterTableMappedUserAuthContext` - Modifies user auth context table structure
- `dropIndexAtColumnUsernameAtTableAuthUser` - Removes specific index from auth user table

### 6.6 Viewing Migration Status

To check which migrations have been executed, query the `migrationscriptlog` table:

```sql
-- View all successful migrations
SELECT name, commitid, startdate, enddate, remark
FROM migrationscriptlog
WHERE issuccessful = true
ORDER BY startdate DESC;

-- Check if a specific migration has run
SELECT * FROM migrationscriptlog
WHERE name = 'populateTableViewDefinition'
AND issuccessful = true;

-- View failed migrations
SELECT name, remark, startdate
FROM migrationscriptlog
WHERE issuccessful = false;
```

### 6.7 Best Practices

1. **Always backup before migrations**: Create database backups before enabling migration scripts in production
2. **Test in non-production first**: Run migrations in development/staging environments before production
3. **Review migration logs**: Check the `migrationscriptlog` table and application logs after migrations
4. **Use specific migration lists**: Instead of `execute_all=true`, list specific migrations needed for your upgrade
5. **Monitor execution time**: Some migrations can be time-consuming on large datasets
6. **Check backup tables**: Some migrations create backup tables (e.g., `accountaccess_backup_2019_05_17_11_16_32_134`)

### 6.8 Example Configuration for Upgrades

When upgrading OBP-API to a new version that requires migrations:

```properties
# In default.props or production.default.props

# Enable migrations for this upgrade
migration_scripts.execute=true

# Specify only the migrations needed for this version
list_of_migration_scripts_to_execute=populateTableViewDefinition,populateTableAccountAccess

# Other required settings
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://localhost:5432/obp_db
```

After the upgrade completes successfully:

1. Verify migrations in `migrationscriptlog` table
2. Test critical functionality
3. Optionally disable migrations or remove from the list for future restarts:
   ```properties
   migration_scripts.execute=false
   ```

### 6.9 Troubleshooting

**Problem**: Migration doesn't run even though enabled

**Solution**:

- Check that the migration name is spelled correctly in `list_of_migration_scripts_to_execute`
- Verify the migration hasn't already run successfully (check `migrationscriptlog` table)
- Ensure `migration_scripts.execute=true` is set

**Problem**: Migration fails with an error

**Solution**:

- Check the `remark` field in `migrationscriptlog` for error details
- Review application logs for full stack traces
- Verify database permissions are sufficient
- Check for data integrity issues that might prevent the migration

**Problem**: Want to re-run a failed migration

**Solution**:

- Failed migrations (where `issuccessful=false`) can be re-run automatically
- Simply restart the application with the migration still enabled
- Successful migrations will not re-run unless you manually delete the success record from `migrationscriptlog`

---

## 7. Authentication and Security

### 7.1 Authentication Methods

OBP-API supports multiple authentication methods to accommodate different use cases and integration scenarios.

#### 7.1.1 OAuth 2.0

**Overview:** Modern authorization framework supporting various grant types

**Supported Grant Types:**

- Authorization Code (recommended for web apps)
- Client Credentials (for server-to-server)
- Implicit (deprecated, not recommended)

**Configuration:**

```properties
allow_oauth2_login=true
oauth2.jwk_set.url=https://idp.example.com/jwks
```

**Authorization Code Flow:**

```bash
# 1. Authorization request
GET /oauth/authorize?
  response_type=code&
  client_id=CLIENT_ID&
  redirect_uri=CALLBACK_URL&
  scope=openid profile&
  state=RANDOM_STATE

# 2. Token exchange
POST /oauth/token
Content-Type: application/x-www-form-urlencoded

grant_type=authorization_code&
code=AUTH_CODE&
redirect_uri=CALLBACK_URL&
client_id=CLIENT_ID&
client_secret=CLIENT_SECRET

# 3. API call with bearer token
GET /obp/v5.1.0/users/current
Authorization: Bearer ACCESS_TOKEN
```

#### 7.1.2 OpenID Connect (OIDC)

**Overview:** Identity layer on top of OAuth 2.0 providing user authentication

**Providers:**

- **Production:** Keycloak, Google, Yahoo, Auth0, Azure AD
- **Development:** OBP-OIDC

**Configuration Example (Keycloak):**

```properties
# OpenID Connect Configuration
openid_connect_1.button_text=Keycloak Login
openid_connect_1.client_id=obp-client
openid_connect_1.client_secret=your-secret
openid_connect_1.callback_url=http://localhost:8080/auth/openid-connect/callback
openid_connect_1.endpoint.discovery=http://keycloak:7070/realms/obp/.well-known/openid-configuration
openid_connect_1.endpoint.authorization=http://keycloak:7070/realms/obp/protocol/openid-connect/auth
openid_connect_1.endpoint.userinfo=http://keycloak:7070/realms/obp/protocol/openid-connect/userinfo
openid_connect_1.endpoint.token=http://keycloak:7070/realms/obp/protocol/openid-connect/token
openid_connect_1.endpoint.jwks_uri=http://keycloak:7070/realms/obp/protocol/openid-connect/certs
openid_connect_1.access_type_offline=true
```

**Multiple OIDC Providers:**

```properties
# Provider 1 - Google
openid_connect_1.button_text=Google
openid_connect_1.client_id=google-client-id
openid_connect_1.client_secret=google-secret
openid_connect_1.endpoint.discovery=https://accounts.google.com/.well-known/openid-configuration
openid_connect_1.access_type_offline=false

# Provider 2 - Azure AD
openid_connect_2.button_text=Microsoft
openid_connect_2.client_id=azure-client-id
openid_connect_2.client_secret=azure-secret
openid_connect_2.endpoint.discovery=https://login.microsoftonline.com/common/v2.0/.well-known/openid-configuration
openid_connect_2.access_type_offline=true
```

**JWT Token Validation:**

```properties
# One or more JWKS URLs, comma separated
oauth2.jwk_set.url=http://keycloak:7070/realms/obp/protocol/openid-connect/certs,https://www.googleapis.com/oauth2/v3/certs
```

**Public identity providers (Google, Yahoo, Microsoft):**

`oauth2.oidc_provider` lists the providers advertised at `/well-known`, and it is also the list of public providers whose tokens OBP accepts. When it is set, an id_token from a public provider that is not listed is refused with OBP-20218, even if its JWKS URL is in `oauth2.jwk_set.url`. Providers the operator runs, such as Keycloak and OBP-OIDC, are not affected.

Each public provider can also be limited to your own client ids, so that a token issued to someone else's application is refused:

```properties
oauth2.oidc_provider=obp-oidc,keycloak,google
oauth2.google.allowed_audiences=explorer-client-id.apps.googleusercontent.com
oauth2.microsoft.allowed_audiences=your-azure-application-id
```

Clients send the Google id_token as the Bearer value. Google access tokens are not JWTs, so OBP cannot check them.

#### 7.1.3 Direct Login

**Overview:** Simplified username/password authentication for trusted applications

**Use Cases:**

- Internal applications
- Testing and development
- Mobile apps with secure credential storage

**Implementation:**

```bash
# Direct Login (from v6.0.0; the unversioned path is kept only for older apps)
POST /obp/v6.0.0/my/logins/direct
Content-Type: application/json
DirectLogin: username=user@example.com,
            password=secret,
            consumer_key=CONSUMER_KEY

# Response includes token
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
}

# Subsequent API calls
GET /obp/v5.1.0/users/current
Authorization: DirectLogin token="TOKEN"
```

**Security Considerations:**

- Only use over HTTPS
- Implement rate limiting
- Use strong passwords, checked against the password policy (`GET /obp/v7.0.0/public/password-config`)
- Token expiration and refresh

#### 7.1.4 Sign-In With Ethereum (SIWE)

**Overview:** a user signs in by proving they hold an Ethereum wallet (EIP-4361). Only externally owned accounts are supported, and the signature is checked locally, with no blockchain node needed.

```bash
# 1. Ask for a challenge (anonymous)
POST /my/logins/siwe/challenge     # returns a nonce and the message to sign

# 2. Send the signed message (anonymous)
POST /my/logins/siwe               # returns a token
```

```properties
allow_siwe=true
siwe.domain=example.com              # expected domain in the message, against phishing
siwe.allowed_chain_ids=1,11155111    # mainnet and Sepolia
siwe.nonce.ttl=300
```

### 7.2 JWT Token Structure

**Standard Claims:**

```json
{
  "iss": "http://keycloak:7070/realms/obp",
  "sub": "user-uuid",
  "aud": "obp-client",
  "exp": 1704067200,
  "iat": 1704063600,
  "email": "user@example.com",
  "name": "John Doe",
  "preferred_username": "johndoe"
}
```

**JWT Validation Process:**

1. Verify signature using JWKS
2. Check issuer matches configured provider
3. Validate expiration time
4. Verify audience claim
5. Extract user identifier

**Troubleshooting:**

- **OBP-20208 (Cannot match the issuer and JWKS URI):** `oauth2.jwk_set.url` has no JWKS URL for the token's issuer. Check the URL, and that the issuer is written the same way (HTTP or HTTPS, trailing slash).
- **OBP-20218:** the token comes from a public provider that is not listed in `oauth2.oidc_provider`.
- Turn on debug logging for `code.api.OAuth2` in `logback.xml` to see each step.

### 7.3 Consumers and Platform Apps

**Consumer:** every application that calls OBP-API is registered as a Consumer. A Consumer has a consumer_id, a key and secret (for OAuth2, the client id and secret), a name, redirect URLs, and optionally a client certificate and a `jwks_uri` for its own keys.

```bash
# Create a Consumer (Role CanCreateConsumer)
POST /obp/v5.1.0/management/consumers

# List Consumers (Role CanGetConsumers)
GET /obp/v5.1.0/management/consumers
```

**Owners:** a Consumer is owned by the User who created it, or, once it is moved into an Organisation, by the Organisation's members together. Owners need no Role to read their Consumers, their usage, Scopes and API Product Subscriptions:

```bash
GET /obp/v7.0.0/my/consumers                                    # the Consumers you own, yours and your Organisations'
GET /obp/v7.0.0/my/consumers/CONSUMER_ID/usage
PUT /obp/v7.0.0/my/consumers/CONSUMER_ID/organisation           # move it into an Organisation you are an admin of
POST /obp/v7.0.0/my/organisations                               # create an Organisation; you become its admin
```

**Grant types:** a Consumer's grant types control how tokens can be obtained through it: whether people can log in through it, whether the application can get a token for itself (`client_credentials`), or both. A Consumer with no grant types set can be used in every way. Grant types do not decide what the application may do with a token.

**Platform Apps:** a Platform App is an application the installation runs as part of its own deployment, such as the Portal, API Manager, Opey, Sentinel, Cohort, Conformator or a Bank Node. Only a Platform App can act as itself on its Consumer's Scopes (see 8.7).

1. An administrator marks the Consumer as a Platform App (Role CanCreatePlatformApp).
2. The app declares the Scopes it needs, and what each one is for, every time it starts.
3. An administrator with CanGetPlatformApps sees which declared Scopes are held and which are missing, and grants the missing ones.

```bash
POST /obp/v7.0.0/management/platform-apps            # mark a Consumer as a Platform App
GET  /obp/v7.0.0/management/platform-apps            # list them, with each declared Scope held or not
PUT  /obp/v7.0.0/consumers/current/platform-app      # the app declares its Scopes
GET  /obp/v7.0.0/consumers/current/scopes            # the app reads the Scopes it holds
POST /obp/v7.0.0/consumers/CONSUMER_ID/scopes        # grant a Scope
```

OPERATORS: mark every application that acts as itself as a Platform App. Without the mark, a Consumer's Scopes only work as a limit on people.

See the Glossary items Consumer, Organisation, Platform Apps, Consumer Grant Types and API.Entitlements and Scopes.

### 7.4 Mutual TLS and PSD2 Certificates

In production, mTLS is ended at a reverse proxy, which forwards the verified client certificate to OBP-API in the `PSD2-CERT` header. OBP-API reads the certificate in a standard form, whichever way the proxy encoded it.

```properties
# Name the proxy, so that its own certificate is not mistaken for the caller's
mtls.trusted_proxy.1.issuer=CN=Your Internal CA,O=Your Org,C=DE
mtls.trusted_proxy.1.subject=CN=nginx-prod-1,O=Your Org,C=DE

# Whether a forwarded PSD2-CERT is trusted when the sender presented no client certificate.
# Set false once the proxy itself uses mTLS.
mtls.trust_forwarded_header_without_tls=true
```

For development only (`run.mode=development`), the http4s server can end mTLS itself with `mtls.enabled=true`, or with `./flushall_fast_build_and_run.sh --mtls`.

---

## 8. Access Control and Security Mechanisms

### 8.1 Role-Based Access Control (RBAC)

**Overview:** OBP uses an entitlement-based system where users are granted specific roles that allow them to perform certain operations.

**Core Concepts:**

- **Role:** permission to call a set of endpoints, for example `CanCreateCustomer`.
- **Entitlement:** a Role held by a User, at a bank id or at system level.
- **Scope:** a Role held by a Consumer (an application). See 8.7 for when a Scope counts.
- **Group:** a named list of Roles at one bank id. Adding a User to a Group grants them its Roles as ordinary Entitlements.

**Role names** follow the pattern `Can[Action][Resource][AtOneBank]`, for example `CanGetCustomersAtOneBank`.

- **Bank Roles** act on one bank and are granted at that bank's id, for example `CanCreateCustomer` or `CanCreateBranch`.
- **System Roles** act on the instance itself and are granted with an empty bank_id, for example `CanCreateBank` or `CanReadMetrics`.
- **Roles for a space** (Dynamic Entities, Files) are granted at the space's bank id, or at `SYS` for the system space.

Roles that let a holder act at any bank (`...AtAnyBank`) are being retired in favour of Roles granted at each bank where they are needed. Since September 2026, seven Roles that were instance-wide are granted per bank.

**Common Roles:**

| Role                            | Description                    | Granted at |
| ------------------------------- | ------------------------------ | ---------- |
| `CanCreateAccount`              | Create bank accounts           | Bank       |
| `CanCreateCustomer`             | Create customers               | Bank       |
| `CanCreateBranch`               | Create branch records          | Bank       |
| `CanCreateEntitlementAtOneBank` | Grant Roles at one bank        | Bank       |
| `CanDeleteEntitlementAtOneBank` | Remove Roles at one bank       | Bank       |
| `CanGetAnyUser`                 | View any user details          | System     |
| `CanReadMetrics`                | View API metrics               | System     |
| `CanCreateConsumer`             | Create Consumers               | System     |

**Listing all Roles:** `GET /obp/v2.1.0/roles` lists every Role, with whether it needs a bank id. API Explorer shows the Roles each endpoint needs. The source is `obp-api/src/main/scala/code/api/util/ApiRole.scala`.

**Granting Entitlements:**

```bash
# A bank Role
POST /obp/v7.0.0/users/USER_ID/entitlements
Authorization: DirectLogin token="ADMIN_TOKEN"
Content-Type: application/json

{
  "bank_id": "gh.29.uk",
  "role_name": "CanCreateAccount"
}

# A system Role: empty bank_id
{
  "bank_id": "",
  "role_name": "CanGetAnyUser"
}
```

v7.0.0 answers 404 when the bank does not exist. Each Entitlement records who granted it (`granted_by_user_id`) and how (`created_by_process`), and the User is emailed when they are granted a Role.

**Checking a Role:** `GET /obp/v7.0.0/banks/BANK_ID/my/roles/ROLE_NAME` (use `SYS` for a system Role) tells the caller whether they hold it.

**Super Admin Bootstrap:**

```properties
# In props file (temporary, for bootstrap only)
super_admin_user_ids=uuid-1,uuid-2

# After bootstrap, grant CanCreateEntitlementAtAnyBank
# Then remove super_admin_user_ids from props
```

A super admin can grant Roles, and also holds a few virtual Roles, such as CanGetEntitlementRequestsAtAnyBank, so that on a new instance they can see and accept requests for Roles. See the Glossary item Virtual Entitlements.

**Bootstrap OIDC Operator Consumer:**

OBP can bootstrap a Consumer (Application) for OBP-OIDC at startup. This allows OBP-OIDC to authenticate as an application (without a User) and manage consumers via the API, eliminating the need for direct database access.

The bootstrap consumer is granted the following Scopes: `CanGetConsumers`, `CanCreateConsumer`, `CanVerifyOidcClient`, `CanGetOidcClient`, `CanGetOidcConsent`.

These endpoints can be called by a logged-in User with Entitlements, or by the Application acting as itself with its Consumer's Scopes (see 8.7). A User calling through the Consumer does not get its Scopes.

```properties
# Bootstrap OIDC Operator Consumer
# Both values must be between 10 and 250 characters.
oidc_operator_consumer_key=your-consumer-key-here
oidc_operator_consumer_secret=your-consumer-secret-here
```

Note: If you use the Bootstrap OIDC Operator Consumer, you may not need the Bootstrap OIDC Operator User, depending on how OBP-OIDC implements its authentication.

**Checking User Entitlements:**

```bash
GET /obp/v5.1.0/users/USER_ID/entitlements
Authorization: DirectLogin token="TOKEN"
```

### 8.2 Consent Management

**Overview:** PSD2-compliant consent mechanism for controlled data access

**Consent Types:**

- Account Information (AIS)
- Payment Initiation (PIS)
- Confirmation of Funds (CoF)
- Variable Recurring Payments (VRP) - See [use_cases.md](use_cases.md#1-variable-recurring-payments-vrp) for comprehensive VRP documentation

**Consent Lifecycle:**

```
┌─────────────┐     ┌──────────────┐     ┌──────────────┐
│   INITIATED │────►│   ACCEPTED   │────►│   REVOKED    │
└─────────────┘     └──────────────┘     └──────────────┘
       │                    │
       │                    ▼
       │            ┌──────────────┐
       └───────────►│   REJECTED   │
                    └──────────────┘
```

**Creating a Consent:**

```bash
POST /obp/v5.1.0/my/consents/IMPLICIT
Authorization: Bearer ACCESS_TOKEN
Content-Type: application/json

{
  "everything": false,
  "account_access": [{
    "account_id": "account-123",
    "view_id": "owner"
  }],
  "valid_from": "2024-01-01T00:00:00Z",
  "time_to_live": 7776000,
  "email": "user@example.com"
}

Note: Replace `IMPLICIT` with `SMS` or `EMAIL` for other SCA methods.
```

**Challenge Flow (SCA):**

```bash
# 1. Create consent - returns challenge
POST /obp/v5.1.0/banks/BANK_ID/consents/CONSENT_ID/challenge

# 2. Answer challenge
POST /obp/v5.1.0/banks/BANK_ID/consents/CONSENT_ID/challenge
{
  "answer": "123456"
}
```

**Consent for Opey:**

```properties
# Skip SCA for trusted consumer pairs
skip_consent_sca_for_consumer_id_pairs=[{
  "grantor_consumer_id": "api-explorer-id",
  "grantee_consumer_id": "opey-id"
}]
```

**Pagination:**

The `getMyConsents` endpoint supports pagination via `offset` and `limit` query parameters for managing large numbers of consents.

**Consent settings:**

- With `consents.allowed=false` (the default), every endpoint that creates a consent refuses with 401 OBP-35007, before a challenge is sent or anything is stored.
- An OBP consent left INITIATED, because its challenge was never answered, is rejected after `obp_unfinished_consents_time_in_seconds` (default 6 hours).
- A PSU can refuse a consent they have not yet authorised, without SCA.
- `GET /obp/v7.0.0/public/consent-config` tells an application the longest time a consent may last, so it can ask for the right one.

### 8.3 Views System

**Overview:** Fine-grained control over what data is visible to different actors

**Standard Views:**

- `owner` - Full account access (account holder)
- `accountant` - Transaction data, no personal info
- `auditor` - Read-only comprehensive access
- `public` - Public information only

**Custom Views:**

```bash
POST /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/views
{
  "name": "manager_view",
  "description": "Branch manager view",
  "is_public": false,
  "which_alias_to_use": "private",
  "hide_metadata_if_alias_used": false,
  "allowed_permissions": [
    "can_see_transaction_description",
    "can_see_transaction_amount",
    "can_see_transaction_currency"
  ]
}
```

Besides these, OBP has system views used by the Berlin Group and UK Open Banking consents.

**Consumer Account Access (v7.0.0):** a view of an account can also be granted to an application, so that a service can act on the account as itself, with its own client-credentials token, without a stand-in User. The Consumer must be a Platform App. The owner view and public views cannot be granted to a Consumer, so give it a custom view with only the permissions it needs, for example `can_add_transaction_request_to_any_account` to initiate payments.

```bash
POST   /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/consumer-account-access
GET    /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/consumer-account-access
DELETE /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/consumer-account-access/CONSUMER_ACCOUNT_ACCESS_ID
```

### 8.4 Rate Limiting

**Overview:** Protect API resources from abuse and ensure fair usage.

For comprehensive details on Rate Limiting architecture, aggregation logic, and the single source of truth implementation, see the **Rate Limiting** entry in the API Glossary.

**Configuration:**

```properties
# Enable rate limiting
use_consumer_limits=true

# Redis backend
cache.redis.url=127.0.0.1
cache.redis.port=6379

# Anonymous access limit (per hour)
user_consumer_limit_anonymous_access=1000
```

**Managing Rate Limits:**

Create rate limits:

```bash
POST /obp/v6.0.0/management/consumers/CONSUMER_ID/consumer/rate-limits
{
  "from_date": "2024-01-01T00:00:00Z",
  "to_date": "2024-12-31T23:59:59Z",
  "per_second_rate_limit": "10",
  "per_minute_rate_limit": "100",
  "per_hour_rate_limit": "1000",
  "per_day_rate_limit": "10000",
  "per_week_rate_limit": "50000",
  "per_month_rate_limit": "200000"
}
```

Update rate limits:

```bash
PUT /obp/v6.0.0/management/consumers/CONSUMER_ID/consumer/rate-limits/RATE_LIMITING_ID
{
  "from_date": "2024-01-01T00:00:00Z",
  "to_date": "2024-12-31T23:59:59Z",
  "per_second_rate_limit": "10",
  "per_minute_rate_limit": "100",
  "per_hour_rate_limit": "1000",
  "per_day_rate_limit": "10000",
  "per_week_rate_limit": "50000",
  "per_month_rate_limit": "200000"
}
```

Query active rate limits (current date/time):

```bash
GET /obp/v6.0.0/management/consumers/CONSUMER_ID/active-rate-limits
```

Query active rate limits for a specific hour:

```bash
GET /obp/v6.0.0/management/consumers/CONSUMER_ID/active-rate-limits/DATE_WITH_HOUR
```

Where `DATE_WITH_HOUR` is in format `YYYY-MM-DD-HH` in **UTC timezone** (e.g., `2025-12-31-13` for hour 13:00-13:59 UTC on Dec 31, 2025).

Rate limits are cached and queried at hour-level granularity for performance. All hours are interpreted in UTC for consistency.

**Rate Limit Headers:**

```
HTTP/1.1 429 Too Many Requests
X-Rate-Limit-Limit: 100
X-Rate-Limit-Remaining: 0
X-Rate-Limit-Reset: 45

{
  "error": "OBP-10018: Too Many Requests. We only allow 100 requests per minute for this Consumer.",
  "consumer_id": "CONSUMER_ID"
}
```

**Key Concepts:**

- **Multiple Records**: Consumers can have multiple overlapping rate limit records
- **Aggregation**: Active limits are summed together (positive values only)
- **Single Source of Truth**: `RateLimitingUtil.getActiveRateLimitsWithIds()` calculates all active limits consistently
- **Unlimited**: A value of `-1` means unlimited for that time period

**IP penalties:** an operator can put a temporary per-minute limit on one IP address, on every endpoint, checked before all other rate limits. A limit of 0 refuses every request from that address, with 429 OBP-10062. Penalties are kept in Redis, so every instance applies them, and they expire after at most a week.

```bash
POST   /obp/v7.0.0/management/ip-penalties               # Role CanCreateIpPenalty
GET    /obp/v7.0.0/management/ip-penalties               # Role CanGetIpPenalties
DELETE /obp/v7.0.0/management/ip-penalties/IP_ADDRESS    # Role CanDeleteIpPenalty
```

**Documentation reads:** public documentation (resource docs, message docs, the Glossary, tags and so on) has its own per-IP limit, the "documentation" scope: 60 a minute, 1,000 an hour and 10,000 a day. It only warns until `self_service.rate_limit.documentation.mode=enforce` is set.

### 8.5 Attribute-Based Access Control (ABAC)

**Status:** New in v6.0.0

**Purpose:** ABAC provides fine-grained access control using Scala functions that evaluate contextual attributes to determine access permissions.

**Overview:**

ABAC rules are Scala functions that return Boolean values. Rules can access 21+ contextual parameters including:

- Authenticated user information
- User attributes (non-personal)
- Authentication context (provider, type)
- Optional objects: Bank, Account, Transaction, Customer, View

**Key Endpoints:**

```bash
# ABAC Rules Management
POST   /obp/v6.0.0/management/abac-rules                    # Create rule
GET    /obp/v6.0.0/management/abac-rules                    # List rules
GET    /obp/v6.0.0/management/abac-rules/ABAC_RULE_ID       # Get rule
PUT    /obp/v6.0.0/management/abac-rules/ABAC_RULE_ID       # Update rule
DELETE /obp/v6.0.0/management/abac-rules/ABAC_RULE_ID       # Delete rule

# Schema and Validation
GET    /obp/v6.0.0/management/abac-rules-schema             # Get available parameters
POST   /obp/v6.0.0/management/abac-rules/validate           # Validate rule code

# Execution
POST   /obp/v6.0.0/management/abac-rules/ABAC_RULE_ID/execute  # Execute rule
POST   /obp/v6.0.0/management/abac-policies/POLICY/execute     # Execute policy
```

**Example ABAC Rule:**

```scala
// Rule: Allow access only during business hours for non-admin users
val isAdmin = userAttributes.exists(_.name == "role" && _.value == "admin")
val hour = java.time.LocalTime.now().getHour
val isBusinessHours = hour >= 9 && hour < 17

isAdmin || isBusinessHours
```

**Safety Checks:**

- **AbacRuleStatisticallyTooPermissive**: When creating or updating an ABAC rule, the engine samples existing users and evaluates whether the rule would grant access to a statistically excessive proportion. If so, the rule is rejected with an `AbacRuleStatisticallyTooPermissive` error. This prevents accidentally creating overly broad rules.

**ABAC for Account Access:**

ABAC rules can be used to control account-level access, not just endpoint-level access. The ABAC engine is integrated into the account permission checking flow.

**Related Roles:**

- CanCreateAbacRule, CanGetAbacRule, CanUpdateAbacRule, CanDeleteAbacRule
- CanExecuteAbacRule, CanGetAbacRuleSchema, CanValidateAbacRule

### 8.6 User Attributes and Personal Data Fields

**Status:** New in v6.0.0

**Purpose:** Manage user-associated data with clear separation between ABAC-accessible attributes and private personal data fields.

**User Attributes** (Non-Personal):

User attributes are key-value pairs that can be used in ABAC rules. They require specific roles to create/modify.

```bash
POST   /obp/v6.0.0/users/USER_ID/attributes                       # Create
GET    /obp/v6.0.0/users/USER_ID/attributes                       # List
GET    /obp/v6.0.0/users/USER_ID/attributes/USER_ATTRIBUTE_ID     # Get
PUT    /obp/v6.0.0/users/USER_ID/attributes/USER_ATTRIBUTE_ID     # Update
DELETE /obp/v6.0.0/users/USER_ID/attributes/USER_ATTRIBUTE_ID     # Delete
```

**Personal Data Fields** (User-Managed):

Personal Data Fields are managed by users themselves without requiring special roles. For privacy, Personal Data Fields are NOT available in ABAC rules.

```bash
POST   /obp/v6.0.0/my/personal-data-fields                       # Create
GET    /obp/v6.0.0/my/personal-data-fields                       # List
GET    /obp/v6.0.0/my/personal-data-fields/USER_ATTRIBUTE_ID     # Get
PUT    /obp/v6.0.0/my/personal-data-fields/USER_ATTRIBUTE_ID     # Update
DELETE /obp/v6.0.0/my/personal-data-fields/USER_ATTRIBUTE_ID     # Delete
```

**Key Distinction:**

| Feature | User Attributes | Personal Data Fields |
|---------|-----------------|----------------------|
| Who manages | Administrators | Users themselves |
| Roles required | Yes | No |
| Available in ABAC | Yes | No (privacy) |
| Use case | Access control | User preferences |

### 8.7 Entitlements and Scopes

**Purpose:** Decide where a Role comes from on each request: a person's Entitlement, or an application's Scope.

**How it works:**

Who is acting on the request decides, the same way on every endpoint:

| Who is acting | Where the Role must come from |
|---------------|-------------------------------|
| A person | An Entitlement held by the User |
| The application acting as itself | A Scope held by its Consumer |

The application acts as itself only if both of these hold:

1. Its Consumer is a Platform App.
2. It calls with no User, or as its own client-credentials User (provider `obp-oidc#client`, or `keycloak#client` for a Keycloak service account).

A Consumer that is not a Platform App can still hold Scopes. They then work only as a limit on people, through `require_scopes_for_all_roles` and `require_scopes_for_listed_roles`. With those props, a person needs the Entitlement and the Consumer they call through needs the Scope.

**Who may call an endpoint at all** is read from its list of possible errors:

- `OBP-20001` (User not logged in), or a Role: a User is required.
- `OBP-20200` (The application cannot be identified) without `OBP-20001`: an identified application is required, and a User is optional. The Berlin Group and UK Open Banking consent and payment endpoints work like this.
- Neither: anyone may call.

**History:** v6.0.0 added a per-endpoint `authMode` (UserOnly, ApplicationOnly, UserXORApplication, UserAndApplication). It was removed in November 2026, because who is acting is a fact about each request, not about the endpoint.

### 8.8 Maker/Checker for Transaction Requests

**Status:** New in v6.0.0

**Purpose:** Enforce separation of duties for transaction request approval, ensuring that the user who creates a transaction request (maker) is not the same user who approves it (checker).

**How It Works:**

1. When a transaction request is created, the `user_id` and `on_behalf_of_user_id` are recorded on the transaction request
2. When a user attempts to answer the transaction request challenge, the system checks that the answering user is different from both the maker and the on-behalf-of user
3. If the checker is the same as the maker, the request is rejected

**View Permissions:**

- `ENFORCE_TRANSACTION_REQUEST_MAKER_CHECKER` - Enable maker/checker enforcement on a view
- `can_bypass_maker_checker_separation` - Allow a user to bypass the maker/checker check (e.g. for single-approval workflows)
- `can_answer_transaction_request_challenge` - Permission to answer transaction request challenges

**Configuration:**

Maker/checker enforcement is controlled via view permissions. Add `ENFORCE_TRANSACTION_REQUEST_MAKER_CHECKER` to a view's allowed permissions to enable it for accounts using that view.

### 8.9 Mandates

**Status:** New in v6.0.0

**Purpose:** Mandates are formal agreements between a corporate customer and a bank defining who can operate an account, what they can do, and under what conditions. They tie together Views, ABAC rules, and Challenges into auditable corporate account governance.

**Data Model:**

Mandates have a three-tier structure:

1. **Mandate** - Top-level container linked to a bank account and customer, with:
   - Status: `ACTIVE`, `SUSPENDED`, `EXPIRED`, `DRAFT`
   - Legal text and validity period
   - Bank ID and account ID

2. **Mandate Provisions** - Each provision maps a mandate clause to an OBP enforcement mechanism:
   - `VIEW_ACCESS` - Links to a View for data access control
   - `ABAC_RULE` - Links to an ABAC rule for attribute-based decisions
   - `SIGNATORY_RULE` - Links to a challenge type for transaction approval

3. **Signatory Panels** - Lists of signatories for multi-signature transaction approval workflows

**Key Endpoints:**

```bash
# Mandate Management
POST   /obp/v6.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/mandates           # Create
GET    /obp/v6.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/mandates           # List
GET    /obp/v6.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/mandates/MANDATE_ID # Get
PUT    /obp/v6.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/mandates/MANDATE_ID # Update
DELETE /obp/v6.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/mandates/MANDATE_ID # Delete

# Mandate Provisions
POST   /obp/v6.0.0/.../mandates/MANDATE_ID/provisions                    # Create
GET    /obp/v6.0.0/.../mandates/MANDATE_ID/provisions                    # List

# Signatory Panels
POST   /obp/v6.0.0/.../mandates/MANDATE_ID/signatory-panels              # Create
GET    /obp/v6.0.0/.../mandates/MANDATE_ID/signatory-panels              # List
```

**Related Roles:**

- CanCreateMandate, CanGetMandate, CanUpdateMandate, CanDeleteMandate
- CanCreateMandateProvision, CanGetMandateProvision, CanUpdateMandateProvision, CanDeleteMandateProvision
- CanCreateSignatoryPanel, CanGetSignatoryPanel, CanUpdateSignatoryPanel, CanDeleteSignatoryPanel

### 8.10 Security Best Practices

**Password Security:**

```properties
# Props encryption using OpenSSL
jwt.use.ssl=true
keystore.path=/path/to/api.keystore.jks
keystore.alias=KEYSTORE_ALIAS

# Encrypted props
db.url.is_encrypted=true
db.url=BASE64_ENCODED_ENCRYPTED_VALUE
```

**Transport Security:**

- Always use HTTPS in production
- Enable HTTP Strict Transport Security (HSTS)
- Use TLS 1.2 or higher
- Implement certificate pinning for mobile apps

**API Security:**

- Validate all input parameters
- Implement request signing
- Use CSRF tokens for web forms
- Enable audit logging
- Regular security updates

**Password Encryption:**

Use OpenSSL-based encryption for sensitive props values:

```properties
# In props
db.url.is_encrypted=true
db.url=BASE64_ENCODED_ENCRYPTED_VALUE
```

---

## 9. Use Cases

This section provides references to detailed use case documentation.

For comprehensive use case examples and implementation guides, see the dedicated [Use Cases Documentation](use_cases.md).

### Available Use Cases

- **Variable Recurring Payments (VRP)** - Enable authorized applications to make multiple payments to a beneficiary over time with varying amounts, subject to pre-defined limits. See [use_cases.md](use_cases.md#1-variable-recurring-payments-vrp) for full details.

**Coming Soon:**

- Account Aggregation
- Payment Initiation Services (PIS)
- Account Information Services (AIS)
- Confirmation of Funds (CoF)
- Dynamic Consent Management
- Multi-Bank Operations

---

## 10. Monitoring, Logging, and Troubleshooting

### 10.1 Logging Configuration

**Logback Configuration (`logback.xml`):**

```xml
<configuration>
  <appender name="FILE" class="ch.qos.logback.core.FileAppender">
    <file>logs/obp-api.log</file>
    <encoder>
      <pattern>%date %level [%thread] %logger{10} - %msg%n</pattern>
    </encoder>
  </appender>

  <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
    <encoder>
      <pattern>%d{HH:mm:ss.SSS} [%thread] %-5level %logger{36} - %msg%n</pattern>
    </encoder>
  </appender>

  <!-- API logging -->
  <logger name="code.api" level="INFO"/>

  <!-- OAuth/OIDC debugging -->
  <logger name="code.api.OAuth2" level="DEBUG"/>
  <logger name="code.api.util.JwtUtil" level="DEBUG"/>

  <!-- Connector logging -->
  <logger name="code.bankconnectors" level="INFO"/>

  <root level="INFO">
    <appender-ref ref="FILE"/>
    <appender-ref ref="CONSOLE"/>
  </root>
</configuration>
```

**Component-Specific Logging:**

```xml
<!-- Enable specific components -->
<logger name="code.bankconnectors.Connector" level="TRACE"/>
<logger name="code.api.util.RateLimiting" level="DEBUG"/>
```

### 10.2 API Metrics

**Metrics Endpoint:**

```bash
GET /obp/v5.1.0/management/metrics
Authorization: DirectLogin token="TOKEN"

# With filters
GET /obp/v5.1.0/management/metrics?
  from_date=2024-01-01T00:00:00Z&
  to_date=2024-01-31T23:59:59Z&
  consumer_id=CONSUMER_ID&
  user_id=USER_ID&
  implemented_by_partial_function=getBank&
  verb=GET
```

**Aggregate Metrics:**

```bash
GET /obp/v5.1.0/management/aggregate-metrics
{
  "aggregate_metrics": [{
    "count": 1500,
    "average_response_time": 145.3,
    "minimum_response_time": 23,
    "maximum_response_time": 2340
  }]
}
```

**Top APIs:**

```bash
GET /obp/v5.1.0/management/metrics/top-apis
```

**Elasticsearch Integration:**

```properties
# Enable ES metrics
es.metrics.enabled=true
es.metrics.url=http://elasticsearch:9200
es.metrics.index=obp-metrics

# Query via API
POST /obp/v5.1.0/search/metrics
```

### 10.3 Monitoring Endpoints

**App Directory (Root URL):**

The root URL (`/`) serves an App Directory page that returns JSON with:

- `app_directory` - List of configured applications (name, key, URL) from props
- `discovery_endpoints` - Links to API info, resource docs, well-known, banks endpoints
- `links` - GitHub, TESOBE links

This provides a discoverable entry point for the API server.

**Health Check:**

```bash
GET /obp/v5.1.0/root
{
  "version": "v5.1.0",
  "version_status": "STABLE",
  "git_commit": "abc123...",
  "connector": "mapped"
}
```

**Connector Status:**

```bash
GET /obp/v5.1.0/connector-loopback
{
  "connector_version": "mapped_2024",
  "git_commit": "def456...",
  "duration_time": "10 ms"
}
```

**Database Info:**

```bash
GET /obp/v5.1.0/database/info
{
  "name": "PostgreSQL",
  "version": "13.8",
  "git_commit": "...",
  "date": "2024-01-15T10:30:00Z"
}
```

**Rate Limiting Status:**

```bash
GET /obp/v5.1.0/rate-limiting
{
  "enabled": true,
  "technology": "REDIS",
  "service_available": true,
  "is_active": true
}
```

**Telemetry:** aggregated figures about each running instance: requests per endpoint, connector calls, Redis commands, cache hits and misses, the database pool, memory, garbage collection and threads. They are not API Metrics, and carry no identities.

```properties
# A separate port serving /telemetry in the Prometheus text format. It has no authentication:
# never publish it outside the host or cluster.
telemetry.port.enabled=true
telemetry.port=9464
```

```bash
GET /obp/v7.0.0/management/telemetry                          # the same figures as JSON, Role CanGetTelemetry
```

**Deployment checks:** `GET /obp/v7.0.0/management/system/diagnostics/deployment` (Role CanGetConfig) checks the set-up from props and the last 15 minutes of traffic: whether client addresses are passed on correctly through proxies, rate limits, the root log level, Telemetry, Redis and lost API Metrics. Set `trust.proxy.peers` to the addresses of your proxies, so that forwarded client addresses are believed only from them.

**Traffic sources:** `GET /obp/v7.0.0/management/traffic/top-callers?window=1|5|15` (Role CanGetTrafficSources) shows the busiest Consumers, IP addresses and endpoints on the answering instance over the last 1, 5 or 15 minutes.

**Log cache:** `GET /obp/v5.1.0/system/log-cache/LEVEL` returns the newest log lines of a level (trace, debug, info, warning, error, all). Monitoring services such as OBP-Sentinel read it as Platform Apps.

### 10.4 Common Issues and Troubleshooting

#### 10.4.1 Authentication Issues

**Problem:** OBP-20208: Cannot match the issuer and JWKS URI

**Solution:**

```properties
# Ensure issuer matches JWT iss claim
oauth2.jwk_set.url=http://keycloak:7070/realms/obp/protocol/openid-connect/certs

# Check JWT token issuer
curl -X GET http://localhost:8080/obp/v5.1.0/users/current \
  -H "Authorization: Bearer TOKEN" -v

# Enable debug logging
<logger name="code.api.OAuth2" level="DEBUG"/>
```

**Problem:** OAuth signature mismatch

**Solution:**

- Verify consumer key/secret
- Check URL encoding
- Ensure timestamp is current
- Verify signature base string construction

#### 10.4.2 Database Connection Issues

**Problem:** Connection timeout to PostgreSQL

**Solution:**

```bash
# Check PostgreSQL is running
sudo systemctl status postgresql

# Test connection
psql -h localhost -U obp -d obpdb

# Check max connections
# In postgresql.conf
max_connections = 200

# Check connection pool in props
db.url=jdbc:postgresql://localhost:5432/obpdb?...&maxPoolSize=50
```

**Problem:** Database migration needed

**Solution:**

```bash
# OBP-API handles migrations automatically on startup
# Check logs for migration status
tail -f logs/obp-api.log | grep -i migration
```

#### 10.4.3 Redis Connection Issues

**Problem:** Rate limiting not working

**Solution:**

```bash
# Check Redis connectivity
redis-cli ping

# Test from OBP-API server
telnet redis-host 6379

# Check props configuration
cache.redis.url=correct-hostname
cache.redis.port=6379

# Verify rate limiting is enabled
use_consumer_limits=true
```

#### 10.4.4 Memory Issues

**Problem:** OutOfMemoryError

**Solution:**

```bash
# Increase JVM memory
export MAVEN_OPTS="-Xmx2048m -Xms1024m -XX:MaxPermSize=512m"

# For production
java -Xmx4096m -Xms2048m -cp "obp-api/target/obp-api.jar:obp-api/target/lib/*" bootstrap.http4s.Http4sServer

# Monitor memory usage
jconsole  # Connect to JVM process
```

#### 10.4.5 Performance Issues

**Problem:** Slow API responses

**Diagnosis:**

```bash
# Check metrics for slow endpoints
GET /obp/v5.1.0/management/metrics?
  sort_by=duration&
  limit=100

# Enable connector timing logs
<logger name="code.bankconnectors" level="DEBUG"/>
```

OBP-API does not log each database query. To find slow queries, use the database's own log, for example `log_min_duration_statement` in PostgreSQL.

**Solutions:**

- Enable Redis caching
- Optimize database indexes
- Increase connection pool size
- Use Akka remote for distributed setup
- Enable HTTP/2

### 10.5 Debug Tools

**API Call Context:**

```bash
GET /obp/v5.1.0/development/call-context
# Returns current request context for debugging
# Required role: CanGetCallContext
```

**Log Cache:**

```bash
GET /obp/v5.1.0/management/logs/INFO
# Retrieves cached log entries
```

**Testing Endpoints:**

```bash
# Test delay/timeout handling (needs the Role CanGetWaitingForGodot; the delay is capped per instance)
GET /obp/v5.1.0/waiting-for-godot?sleep=1000

# Test rate limiting
GET /obp/v5.1.0/rate-limiting
```

---

## 11. API Documentation and Service Guides

### 11.1 API Explorer II Usage

**Accessing API Explorer II:**

```
http://localhost:5173  # Development
https://apiexplorer.yourdomain.com  # Production
```

**Key Features:**

1. **Browse APIs:** Navigate through 600+ endpoints organized by category
2. **Try APIs:** Execute requests directly from the browser
3. **OAuth Flow:** Built-in OAuth authentication
4. **Collections:** Save and organize frequently-used endpoints
5. **Examples:** View request/response examples
6. **Multi-language:** English and Spanish support

**Authentication Flow:**

1. Click "Login" button
2. Select OAuth provider (OBP-OIDC, Keycloak, etc.)
3. Authenticate with credentials
4. Grant permissions
5. Redirected back with access token

### 11.2 API Versioning

**Accessing Different Versions:**

```bash
# v7.0.0 (latest, BLEEDING-EDGE)
GET /obp/v7.0.0/banks

# v5.1.0 (stable)
GET /obp/v5.1.0/banks

# Berlin Group
GET /berlin-group/v1.3/accounts
```

**Version Status Check:**

```bash
GET /obp/v5.1.0/root
{
  "version": "v5.1.0",
  "version_status": "STABLE"  # or DRAFT, BLEEDING-EDGE
}
```

### 11.3 API Documentation Formats

**Resource Docs (OBP Native Format):**

OBP's native documentation format provides comprehensive endpoint information including roles, example bodies, and implementation details.

```bash
# OBP Standard
GET /obp/v5.1.0/resource-docs/v5.1.0/obp

# Berlin Group
GET /obp/v5.1.0/resource-docs/BGv1.3/obp

# UK Open Banking
GET /obp/v5.1.0/resource-docs/UKv3.1/obp

# Filter by tags
GET /obp/v5.1.0/resource-docs/v5.1.0/obp?tags=Account,Bank

# Filter by functions
GET /obp/v5.1.0/resource-docs/v5.1.0/obp?functions=getBank,getAccounts

# Filter by content type (dynamic/static)
GET /obp/v6.0.0/resource-docs/v6.0.0/obp?content=dynamic
```

**Swagger Documentation:**

Swagger/OpenAPI format for integration with standard API tools.

```bash
# OBP Standard
GET /obp/v5.1.0/resource-docs/v5.1.0/swagger

# Berlin Group
GET /obp/v5.1.0/resource-docs/BGv1.3/swagger

# UK Open Banking
GET /obp/v5.1.0/resource-docs/UKv3.1/swagger
```

**Import to Postman/Insomnia:**

1. Get Swagger JSON from endpoint above
2. Import into API client
3. Configure authentication
4. Test endpoints

**Note:** The Swagger format is generated from Resource Docs. Resource Docs contain additional information not available in Swagger format.

### 11.4 Common API Workflows

#### Workflow 1: Account Information Retrieval

```bash
# 1. Authenticate
POST /obp/v6.0.0/my/logins/direct
DirectLogin: username=user@example.com,password=pwd,consumer_key=KEY

# 2. Get available banks
GET /obp/v5.1.0/banks

# 3. Get accounts at bank
GET /obp/v5.1.0/banks/gh.29.uk/accounts/private

# 4. Get account details
GET /obp/v5.1.0/banks/gh.29.uk/accounts/ACCOUNT_ID/owner/account

# 5. Get transactions
GET /obp/v5.1.0/banks/gh.29.uk/accounts/ACCOUNT_ID/owner/transactions
```

#### Workflow 2: Payment Initiation

```bash
# 1. Authenticate (OAuth2/OIDC recommended)

# 2. Create consent
POST /obp/v5.1.0/my/consents/IMPLICIT
{
  "everything": false,
  "account_access": [...],
  "permissions": ["CanCreateTransactionRequest"]
}

# 3. Create transaction request
POST /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/owner/transaction-request-types/SEPA/transaction-requests
{
  "to": {
    "iban": "DE89370400440532013000"
  },
  "value": {
    "currency": "EUR",
    "amount": "10.00"
  },
  "description": "Payment description"
}

# 4. Answer challenge (if required)
POST /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/owner/transaction-request-types/SEPA/transaction-requests/TR_ID/challenge
{
  "answer": "123456"
}

# 5. Check transaction status
GET /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/owner/transaction-requests/TR_ID
```

#### Workflow 3: Consumer Management

```bash
# 1. Authenticate as admin

# 2. Create consumer
POST /obp/v5.1.0/management/consumers
{
  "app_name": "My Banking App",
  "app_type": "Web",
  "description": "Customer portal",
  "developer_email": "dev@example.com",
  "redirect_url": "https://myapp.com/callback"
}

# 3. Set rate limits
PUT /obp/v6.0.0/management/consumers/CONSUMER_ID/consumer/rate-limits/RATE_LIMITING_ID
{
  "per_minute_call_limit": "100",
  "per_hour_call_limit": "1000"
}

# 4. Monitor usage
GET /obp/v5.1.0/management/metrics?consumer_id=CONSUMER_ID
```

#### Workflow 4: Storing and Sharing a File (v7.0.0)

A File is a document or photograph stored in a space: a bank, or `SYS` for the system space. Its content never changes once stored, and OBP keeps its SHA-256. The media types allowed are at most JPEG, PNG, WebP and PDF, and the content must match its type.

```bash
# 1. Store it, base64 encoded in JSON (Role CanCreateFileAtOneBank at the space)
POST /obp/v7.0.0/banks/BANK_ID/files
{ "file_name": "id-card.png", "media_type": "image/png", "content_base64": "...", "is_public": false }

# 2. Read it and its content (owner, a User given access, or Role CanGetFileAtOneBank)
GET /obp/v7.0.0/banks/BANK_ID/files/FILE_ID
GET /obp/v7.0.0/banks/BANK_ID/files/FILE_ID/content?inline=true

# 3. Attach it to a record, and give a User access
POST /obp/v7.0.0/banks/BANK_ID/files/FILE_ID/attachments  { "record_type": "Customer", "record_id": "CUSTOMER_ID" }
POST /obp/v7.0.0/banks/BANK_ID/files/FILE_ID/access

# 4. Publish it (Role CanCreatePublicFileAtOneBank); public files are served without login
PUT /obp/v7.0.0/banks/BANK_ID/files/FILE_ID/is-public
GET /obp/v7.0.0/banks/BANK_ID/public-files/FILE_ID/content
```

A User can also store personal files without a Role (`POST /obp/v7.0.0/banks/BANK_ID/my/files`), where the space allows it. Every file has a scan status (pending, clean, rejected), and content is served to others only once it is clean.

#### Workflow 5: Assets and Amounts (v7.0.0)

The asset registry decides which currency codes OBP accepts and how many decimal places each one has. It is filled automatically with every currency, metal and accounting unit in ISO 4217, and with the crypto assets XBT, ADA and ETH.

```bash
# Look Assets up (no authentication)
GET /obp/v7.0.0/assets
GET /obp/v7.0.0/assets/OMR                 # 3 decimal places
GET /obp/v7.0.0/assets/chain/CHAIN_SCHEME/CHAIN_ASSET_ID

# A bank adds an Asset it issues, such as a deposit token or a bond (Role CanCreateAsset)
POST /obp/v7.0.0/banks/BANK_ID/assets
```

- Currency codes are case-insensitive: `eur` is stored and compared as `EUR`.
- An amount with more decimal places than its currency allows, such as 12.345 EUR, is refused with 400 OBP-10068. Trailing zeros do not count.
- Currency conversion rounds to the decimal places of the currency converted into, so OMR, KWD and BHD keep three.

#### Workflow 6: Payment Promises and Netting (v7.0.0)

A payment between two banks can be held as a promise, then settled later together with the other promises between the same two banks, as one net transaction. Each promise carries the payer's originator information (FATF Recommendation 16). This needs `open_corridor_enabled=true`.

```bash
# 1. Create a promise: held at PENDING, no Transaction is posted yet
POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/OPEN_CORRIDOR_PROMISE/transaction-requests

# 2. Attach evidence to the promise
POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/transaction-requests/TRANSACTION_REQUEST_ID/open-corridor/promise

# 3. Settle: net the pending promises between a pair of banks and post one Transaction
POST /obp/v7.0.0/banks/BANK_ID/open-corridor/settlements
GET  /obp/v7.0.0/banks/BANK_ID/open-corridor/settlements/SETTLEMENT_ID

# Fees are settled separately
POST /obp/v7.0.0/banks/BANK_ID/open-corridor/fee-settlements
```

The caller is a User with access to the view, or an application acting as itself whose Consumer has been given access to the view (Consumer Account Access, section 8.3).

#### Workflow 7: A Team Subscribes to an API Product (v7.0.0)

A fintech's developers work as a team. They put their application in an Organisation, then subscribe it to an API Product. No Role is needed for any of these calls.

```bash
# 1. Create the team; the caller becomes its admin
POST /obp/v7.0.0/my/organisations
{ "name": "Example Pay" }

# 2. Add a colleague by their user_id
POST /obp/v7.0.0/my/organisations/ORGANISATION_ID/members
{ "user_id": "USER_ID", "member_role": "member" }

# 3. Move the application into the team
PUT /obp/v7.0.0/my/consumers/CONSUMER_ID/organisation
{ "organisation_id": "ORGANISATION_ID" }

# 4. Subscribe it to an API Product
POST /obp/v7.0.0/banks/BANK_ID/api-products/API_PRODUCT_CODE/subscriptions
{ "consumer_id": "CONSUMER_ID" }

# 5. Any member reads the team's subscriptions
GET /obp/v7.0.0/my/api-product-subscriptions
```

The subscription starts as `requested`, unless the product's `BILLING_SYSTEM` attribute is `none`, which activates it at once. When it becomes `active`, OBP-API gives the Consumer the product's rate limits and Scopes. If the product is paid for by card, the Portal sends the developer to OBP-Stripe to pay. See the Glossary items Organisation and API Product Subscription.

---

## 12. Deployment Workflows

### 12.1 Development Workflow

```bash
# 1. Clone and setup
git clone https://github.com/OpenBankProject/OBP-API.git
cd OBP-API
cp obp-api/src/main/resources/props/sample.props.template \
   obp-api/src/main/resources/props/default.props

# 2. Configure for H2 (dev database)
# Edit default.props
db.driver=org.h2.Driver
db.url=jdbc:h2:./obp_api.db;DB_CLOSE_ON_EXIT=FALSE
connector=mapped

# 3. Build and run
mvn clean install -pl .,obp-commons -DskipTests
mvn package -pl obp-api -DskipTests
java -cp "obp-api/target/obp-api.jar:obp-api/target/lib/*" bootstrap.http4s.Http4sServer

# 4. Access
# API: http://localhost:8080
# API Explorer II: http://localhost:5173 (separate repo)
```

### 12.2 Staging Deployment

```bash
# 1. Setup PostgreSQL
sudo -u postgres psql
CREATE DATABASE obpdb_staging;
CREATE USER obp_staging WITH PASSWORD 'secure_password';
GRANT ALL PRIVILEGES ON DATABASE obpdb_staging TO obp_staging;

# 2. Configure props
# Create production.default.props
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://localhost:5432/obpdb_staging?user=obp_staging&password=xxx
connector=mapped
allow_oauth2_login=true

# 3. Build fat JAR
mvn clean package -pl obp-api -am -DskipTests

# 4. Deploy
java -Drun.mode=production -cp "obp-api/target/obp-api.jar:obp-api/target/lib/*" bootstrap.http4s.Http4sServer

# 5. Setup API Explorer II
cd API-Explorer-II
npm install
npm run build
# Deploy dist/ to web server
```

### 12.3 Production Deployment (High Availability)

**Architecture:**

```
                     ┌──────────────┐
                     │  Load        │
                     │  Balancer    │
                     │  (HAProxy)   │
                     └──────┬───────┘
                            │
         ┌──────────────────┼──────────────────┐
         │                  │                  │
    ┌────▼────┐        ┌────▼────┐       ┌────▼────┐
    │ OBP-API │        │ OBP-API │       │ OBP-API │
    │ Node 1  │        │ Node 2  │       │ Node 3  │
    └────┬────┘        └────┬────┘       └────┬────┘
         │                  │                  │
         └──────────────────┼──────────────────┘
                            │
              ┌─────────────┴─────────────┐
              │                           │
         ┌────▼────┐                 ┌────▼────┐
         │ PostgreSQL               │  Redis   │
         │ (Primary +               │ Cluster  │
         │  Replicas)               │          │
         └─────────┘                └──────────┘
```

**Steps:**

1. **Database Setup (PostgreSQL HA):**

```bash
# Primary server
postgresql.conf:
  wal_level = replica
  max_wal_senders = 3

# Standby servers
recovery.conf:
  standby_mode = 'on'
  primary_conninfo = 'host=primary port=5432 user=replicator'
```

2. **Redis Cluster:**

```bash
# 3 masters + 3 replicas
redis-cli --cluster create \
  node1:6379 node2:6379 node3:6379 \
  node4:6379 node5:6379 node6:6379 \
  --cluster-replicas 1
```

3. **OBP-API Configuration (each node):**

```properties
# PostgreSQL connection
db.url=jdbc:postgresql://pg-primary:5432/obpdb?user=obp&password=xxx

# Redis cluster
cache.redis.url=redis-node1:6379,redis-node2:6379,redis-node3:6379
cache.redis.cluster=true

# Session stickiness (important!)
session.provider=redis
```

4. **HAProxy Configuration:**

```haproxy
frontend obp_frontend
    bind *:443 ssl crt /etc/ssl/certs/obp.pem
    default_backend obp_nodes

backend obp_nodes
    balance roundrobin
    option httpchk GET /obp/v5.1.0/root
    cookie SERVERID insert indirect nocache
    server node1 obp-node1:8080 check cookie node1
    server node2 obp-node2:8080 check cookie node2
    server node3 obp-node3:8080 check cookie node3
```

5. **Deploy and Monitor:**

```bash
# Deploy to all nodes
for node in node1 node2 node3; do
    # the lib directory must travel with the jar: the server is launched with
    # -cp "obp-api.jar:lib/*", not -jar (see the systemd unit above)
    scp obp-api/target/obp-api.jar $node:/opt/obp/obp-api.jar
    scp -r obp-api/target/lib $node:/opt/obp/lib
    ssh $node "sudo systemctl restart obp-api"
done

# Monitor health
watch -n 5 'curl -s http://lb-endpoint/obp/v5.1.0/root | jq .version'
```

### 12.4 Docker/Kubernetes Deployment

**Kubernetes Manifests:**

```yaml
# obp-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: obp-api
spec:
  replicas: 3
  selector:
    matchLabels:
      app: obp-api
  template:
    metadata:
      labels:
        app: obp-api
    spec:
      containers:
        - name: obp-api
          image: openbankproject/obp-api:latest
          ports:
            - containerPort: 8080
          env:
            - name: OBP_DB_DRIVER
              value: "org.postgresql.Driver"
            - name: OBP_DB_URL
              valueFrom:
                secretKeyRef:
                  name: obp-secrets
                  key: db-url
            - name: OBP_CONNECTOR
              value: "mapped"
            - name: OBP_CACHE_REDIS_URL
              value: "redis-service"
          resources:
            requests:
              memory: "2Gi"
              cpu: "1000m"
            limits:
              memory: "4Gi"
              cpu: "2000m"
          livenessProbe:
            httpGet:
              path: /obp/v5.1.0/root
              port: 8080
            initialDelaySeconds: 60
            periodSeconds: 10
          readinessProbe:
            httpGet:
              path: /obp/v5.1.0/root
              port: 8080
            initialDelaySeconds: 30
            periodSeconds: 5
---
apiVersion: v1
kind: Service
metadata:
  name: obp-api-service
spec:
  selector:
    app: obp-api
  ports:
    - port: 80
      targetPort: 8080
  type: LoadBalancer
```

**Secrets Management:**

```bash
kubectl create secret generic obp-secrets \
  --from-literal=db-url='jdbc:postgresql://postgres:5432/obpdb?user=obp&password=xxx' \
  --from-literal=oauth-consumer-key='key' \
  --from-literal=oauth-consumer-secret='secret'
```

### 12.5 Backup and Disaster Recovery

**Database Backup:**

```bash
#!/bin/bash
# backup-obp.sh
DATE=$(date +%Y%m%d_%H%M%S)
BACKUP_DIR="/backups/obp"

# Backup PostgreSQL
pg_dump -h localhost -U obp obpdb | gzip > \
  $BACKUP_DIR/obpdb_$DATE.sql.gz

# Backup props files
tar -czf $BACKUP_DIR/props_$DATE.tar.gz \
  /path/to/OBP-API/obp-api/src/main/resources/props/

# Upload to S3 (optional)
aws s3 cp $BACKUP_DIR/obpdb_$DATE.sql.gz \
  s3://obp-backups/database/

# Cleanup old backups (keep 30 days)
find $BACKUP_DIR -name "*.sql.gz" -mtime +30 -delete
```

**Restore Process:**

```bash
# 1. Stop OBP-API
sudo systemctl stop obp-api

# 2. Restore database
gunzip -c obpdb_20240115.sql.gz | psql -h localhost -U obp obpdb

# 3. Restore configuration
tar -xzf props_20240115.tar.gz -C /path/to/restore/

# 4. Start OBP-API
sudo systemctl start obp-api
```

---

## 13. Development Guide

### 13.1 Setting Up Development Environment

**Prerequisites:**

```bash
# Install Java
sdk install java 25-tem

# Install Maven
sdk install maven 3.8.6

# Install SBT (alternative)
sdk install sbt 1.8.2

# Install PostgreSQL
sudo apt install postgresql postgresql-contrib

# Install Redis
sudo apt install redis-server

# Install Git
sudo apt install git
```

**IDE Setup (IntelliJ IDEA):**

1. Install Scala plugin
2. Import project as Maven project
3. Configure JDK (File → Project Structure → SDK)
4. Set VM options: `-Xmx2048m -XX:MaxPermSize=512m`
5. Configure test runner: Use ScalaTest runner
6. Enable annotation processing

**Building from Source:**

```bash
# Clone repository
git clone https://github.com/OpenBankProject/OBP-API.git
cd OBP-API

# Build
mvn clean install -pl .,obp-commons

# Run tests
mvn test

# Run single test
mvn -DwildcardSuites=code.api.directloginTest test

# Run with specific profile
mvn -Pdev clean install
```

### 13.2 Running Tests

**Unit Tests:**

```bash
# All tests
mvn clean test

# Specific test class
mvn -Dtest=MappedBranchProviderTest test

# Pattern matching
mvn -Dtest=*BranchProvider* test

# With coverage
mvn clean test jacoco:report
```

**Integration Tests:**

```bash
# Setup test database
createdb obpdb_test
psql obpdb_test < test-data.sql

# Run integration tests
mvn integration-test -Pintegration

# Test props file
# Create test.default.props
connector=mapped
db.driver=org.h2.Driver
db.url=jdbc:h2:mem:test_db
```

**Test Configuration:**

```scala
// In test class
class AccountTest extends ServerSetup {
  override def beforeAll(): Unit = {
    super.beforeAll()
    // Setup test data
  }

  feature("Account operations") {
    scenario("Create account") {
      val request = """{"label": "Test Account"}"""
      When("POST /accounts")
      val response = makePostRequest(request)
      Then("Account should be created")
      response.code should equal(201)
    }
  }
}
```

### 13.3 Creating Custom Connectors

**Connector Structure:**

```scala
// CustomConnector.scala
package code.bankconnectors

import code.api.util.OBPQueryParam
import code.bankconnectors.Connector
import net.liftweb.common.Box

object CustomConnector extends Connector {

  val connectorName = "custom_connector_2024"

  override def getBankLegacy(bankId: BankId, callContext: Option[CallContext]): Box[(Bank, Option[CallContext])] = {
    // Your implementation
    val bank = // Fetch from your backend
    Full((bank, callContext))
  }

  override def getAccountLegacy(bankId: BankId, accountId: AccountId, callContext: Option[CallContext]): Box[(BankAccount, Option[CallContext])] = {
    // Your implementation
    val account = // Fetch from your backend
    Full((account, callContext))
  }

  // Implement other required methods...
}
```

**Registering Connector:**

```properties
# In props file
connector=custom_connector_2024
```

### 13.4 Creating Dynamic Endpoints

**Define Dynamic Endpoint:**

```bash
POST /obp/v6.0.0/management/dynamic-endpoints
{
  "dynamic_endpoint_id": "my-custom-endpoint",
  "swagger_string": "{
    \"swagger\": \"2.0\",
    \"info\": {\"title\": \"Custom API\"},
    \"paths\": {
      \"/custom-data\": {
        \"get\": {
          \"summary\": \"Get custom data\",
          \"responses\": {
            \"200\": {
              \"description\": \"Success\"
            }
          }
        }
      }
    }
  }",
  "bank_id": "gh.29.uk"
}
```

**Define a Dynamic Entity (v7.0.0):**

A Dynamic Entity is defined in a space: a bank's id, or `SYS` for the system space.

```bash
# Role CanCreateDynamicEntityDefinition, granted at the space
POST /obp/v7.0.0/management/banks/BANK_ID/dynamic-entities
```

OBP then creates the entity's endpoints, under `/obp/v7.0.0/banks/BANK_ID/dynamic-entities/ENTITY_NAME`, and Roles for its records: `CanCreateDynamicEntityRecord_ENTITY_NAME`, `CanGetDynamicEntityRecord_ENTITY_NAME`, `CanUpdateDynamicEntityRecord_ENTITY_NAME` and `CanDeleteDynamicEntityRecord_ENTITY_NAME`, granted at the space. Each record in v7.0.0 carries metadata saying when it was created and last changed, by whom, and on whose behalf.

A Dynamic Resource Doc is also served under its space: `/obp/dynamic-endpoint/banks/BANK_ID/dynamic-resource-doc/REQUEST_URL`. Dynamic Resource Docs can be written in Scala or Java, and checked first with `POST /obp/v7.0.0/management/dynamic-resource-docs/compile`.

To offer a space's entities and docs as an API of its own, publish them as a Domain API, with its own base path and OpenAPI document. To tell an outside system about changes, add a Dynamic Entity webhook. See the Glossary items Space, Domain APIs and Dynamic Entity Webhooks.

### 13.5 Code Style and Conventions

**Scala Code Style:**

```scala
// Good practices
class AccountService {

  // Use descriptive names
  def createNewAccount(bankId: BankId, userId: UserId): Future[Box[Account]] = {

    // Use pattern matching
    account match {
      case Full(acc) => Future.successful(Full(acc))
      case Empty => Future.successful(Empty)
      case Failure(msg, _, _) => Future.successful(Failure(msg))
    }

    // Use for-comprehensions
    for {
      bank <- getBankFuture(bankId)
      user <- getUserFuture(userId)
      account <- createAccountFuture(bank, user)
    } yield account
  }

  // Document public APIs
  /**
   * Retrieves account by ID
   * @param bankId The bank identifier
   * @param accountId The account identifier
   * @return Box containing account or error
   */
  def getAccount(bankId: BankId, accountId: AccountId): Box[Account] = {
    // Implementation
  }
}
```

### 13.6 Contributing to OBP

**Contribution Workflow:**

1. Fork the repository
2. Create feature branch: `git checkout -b feature/amazing-feature`
3. Make changes following code style
4. Write/update tests
5. Run tests: `mvn test`
6. Commit: `git commit -m 'Add amazing feature'`
7. Push: `git push origin feature/amazing-feature`
8. Create Pull Request

**Pull Request Checklist:**

- [ ] Tests pass
- [ ] Code follows style guidelines
- [ ] Documentation updated
- [ ] Changelog updated (if applicable)
- [ ] No merge conflicts
- [ ] Descriptive PR title and description

**Signing Contributor Agreement:**

- Required for first-time contributors
- Sign the Harmony CLA
- Preserves open-source license

---

## 14. Roadmap and Future Development

### 14.1 Overview

The Open Bank Project follows an agile roadmap that evolves based on feedback from banks, regulators, developers, and the community. This section outlines current and future developments across the OBP ecosystem.

### 14.2 Version 7.0.0 APIs and the http4s Stack

**Status:** Done for the server; v7.0.0 is BLEEDING-EDGE

Every API version, the Berlin Group and UK Open Banking APIs, and the login and OpenID Connect routes are now served natively by http4s and Cats Effect IO, on Scala 3. Lift is used only for `Box`, JSON and a few utilities, and Jetty is no longer used. New endpoints are added in v7.0.0.

**Next:**

- Retire the Roles that act at any bank (`...AtAnyBank`) in favour of Roles granted at each bank
- Banks naming their Tenant
- More of the database access in Doobie

### 14.3 OBP-Dispatch (Request Router)

**Status:** In Development

**Purpose:** A lightweight proxy/router to route API requests to different OBP-API implementations.

**Key Features:**

**Routing:**

- Route traffic according to the Resource Docs each backend serves, for example between OBP-API instances in different regions, or to OBP-Trading

**Use Cases:**

1. **Implementation Migration:**
   - Re-implement an endpoint using the v7.0.0 http4s stack

2. **New Endpoint implementation:**
   - Implement a new endpoint using v7.0.0 (http4s) or OBP-Trading

**Deployment:**

```bash
# Build
mvn clean package

# Run
java -jar target/OBP-API-Dispatch-1.0-SNAPSHOT-jar-with-dependencies.jar

# Docker
docker run -p 8080:8080 \
  -v /path/to/application.conf:/config/application.conf \
  obp-dispatch:latest
```

**Architecture:**

```
                    ┌──────────────────┐
                    │   OBP-Dispatch   │
                    │   (Port 8080)    │
                    └────────┬─────────┘
                             │
         ┌───────────────────┼───────────────────┐
         │                   │                   │
    ┌────▼────┐         ┌────▼────┐       ┌─────▼─────┐
    │ OBP-API │         │ OBP-API │       │OBP-Trading│
    │  (EU)   │         │  (US)   │       │  (APAC)   │
    └─────────┘         └─────────┘       └───────────┘
```

## 15. Appendices

### 15.1 Glossary

**Account:** Bank account holding funds

**API Explorer II:** Interactive API documentation tool

**Bank:** Financial institution entity in OBP (also called "Space"; `SYS` is the system space)

**Connector:** Plugin that connects OBP-API to backend systems

**Consumer:** OAuth client application (has consumer key/secret)

**Consent:** Permission granted by user for data access

**Mandate:** Formal agreement between a corporate customer and a bank defining who can operate an account, what they can do, and under what conditions

**Direct Login:** Username/password authentication method

**Dynamic Entity:** User-defined data structure

**Dynamic Endpoint:** User-defined API endpoint

**Platform App:** An application the installation runs as part of its own deployment. Only a Platform App can act as itself on its Consumer's Scopes

**Entitlement:** Permission to perform specific operation (same as Role)

**OIDC:** OpenID Connect identity layer

**Opey:** AI-powered banking assistant

**on_behalf_of_user_id:** The user a request is made on behalf of: for a consent user (a User row created by a Consent, `created_by_consent_id` set) it is the Consent's user; for any other user it is the user itself. Not a stored column on User — resolved from the Consent at read time. Distinct from `user_id`, which is always the authenticated caller

**Props:** Configuration properties file

**Role:** Permission granted to user (same as Entitlement)

**Sandbox:** Development/testing environment

**SCA:** Strong Customer Authentication (PSD2 requirement)

**View:** Permission set controlling data visibility

**Webhook:** HTTP callback triggered by events

See the OBP Glossary for a full list of terms.

### 15.2 Environment Variables Reference

**OBP-API Environment Variables:**

```bash
# Database
OBP_DB_DRIVER=org.postgresql.Driver
OBP_DB_URL=jdbc:postgresql://localhost:5432/obpdb

# Connector
OBP_CONNECTOR=mapped

# Redis
OBP_CACHE_REDIS_URL=localhost
OBP_CACHE_REDIS_PORT=6379

# OAuth
OBP_OAUTH_CONSUMER_KEY=key
OBP_OAUTH_CONSUMER_SECRET=secret

# OIDC
OBP_OAUTH2_JWK_SET_URL=http://oidc:9000/jwks
OBP_OPENID_CONNECT_ENABLED=true

# Rate Limiting
OBP_USE_CONSUMER_LIMITS=true

# Logging
OBP_LOG_LEVEL=INFO
```

**Opey II Environment Variables:**

```bash
# LLM Provider
MODEL_PROVIDER=anthropic
MODEL_NAME=claude-sonnet-5.5
ANTHROPIC_API_KEY=sk-...

# OBP API
OBP_BASE_URL=http://localhost:8080
OBP_USERNAME=user@example.com
OBP_PASSWORD=password
OBP_CONSUMER_KEY=consumer-key

# Vector Database
QDRANT_HOST=localhost
QDRANT_PORT=6333

# Tracing
LANGCHAIN_TRACING_V2=true
LANGCHAIN_API_KEY=lsv2_pt_...
```

### 15.3 OBP API props examples

see sample.props.template for comprehensive list of props

**Core Settings:**

```properties
# Server Mode
server_mode=apis,portal  # portal | apis | apis,portal
run.mode=production  # development | production | test

# HTTP Server
http.port=8080
https.port=8443

# Database
db.driver=org.postgresql.Driver
db.url=jdbc:postgresql://localhost:5432/obpdb?user=obp&password=xxx

# Connector
connector=mapped  # mapped | rabbitmq_vOct2024 | akka_vDec2018 | rest_vMar2019 | grpc_vFeb2026 | star

# Redis Cache
cache.redis.url=127.0.0.1
cache.redis.port=6379

# OAuth 2.0
allow_oauth2_login=true
oauth2.jwk_set.url=http://localhost:9000/jwks

# OpenID Connect
openid_connect_1.button_text=Login
openid_connect_1.client_id=client-id
openid_connect_1.client_secret=secret
openid_connect_1.callback_url=http://localhost:8080/callback
openid_connect_1.endpoint.discovery=http://oidc/.well-known/openid-configuration

# Rate Limiting
use_consumer_limits=true
user_consumer_limit_anonymous_access=60

# Admin
super_admin_user_ids=uuid1,uuid2

# Sandbox
allow_sandbox_data_import=true

# API Explorer II
api_explorer_url=http://localhost:5173

# Security
jwt.use.ssl=false
keystore.path=/path/to/keystore.jks

# Webhooks
webhooks.enabled=true

# Akka
akka.remote.enabled=false
akka.remote.hostname=localhost
akka.remote.port=2662

# Elasticsearch
es.metrics.enabled=false
es.metrics.url=http://localhost:9200

# Session
session.timeout.minutes=30

# CORS
allow_cors=true
allowed_origins=http://localhost:5173
```

### 15.4 Complete Error Codes Reference

#### Infrastructure / Config Level (OBP-00XXX)

| Error Code | Message                        | Description                          |
| ---------- | ------------------------------ | ------------------------------------ |
| OBP-00001  | Hostname not specified         | Props configuration missing hostname |
| OBP-00002  | Data import disabled           | Sandbox data import not enabled      |
| OBP-00003  | Transaction disabled           | Transaction requests not enabled     |
| OBP-00005  | Public views not allowed       | Public views disabled in props       |
| OBP-00008  | API version not supported      | Requested API version not enabled    |
| OBP-00009  | Account firehose not allowed   | Account firehose disabled in props   |
| OBP-00010  | Missing props value            | Required property not configured     |
| OBP-00011  | No valid Elasticsearch indices | ES indices not configured            |
| OBP-00012  | Customer firehose not allowed  | Customer firehose disabled           |
| OBP-00013  | API instance id not specified  | Instance ID missing from props       |
| OBP-00014  | Mandatory properties not set   | Required props missing               |

#### Exceptions (OBP-01XXX)

| Error Code | Message         | Description             |
| ---------- | --------------- | ----------------------- |
| OBP-01000  | Request timeout | Backend service timeout |

#### WebUI Props (OBP-08XXX)

| Error Code | Message                    | Description             |
| ---------- | -------------------------- | ----------------------- |
| OBP-08001  | Invalid WebUI props format | Name format incorrect   |
| OBP-08002  | WebUI props not found      | Invalid WEB_UI_PROPS_ID |

#### Dynamic Entities/Endpoints (OBP-09XXX)

| Error Code | Message                          | Description                     |
| ---------- | -------------------------------- | ------------------------------- |
| OBP-09001  | DynamicEntity not found          | Invalid DYNAMIC_ENTITY_ID       |
| OBP-09002  | DynamicEntity name exists        | Duplicate entityName            |
| OBP-09003  | DynamicEntity not exists         | Check entityName                |
| OBP-09004  | DynamicEntity missing argument   | Required argument missing       |
| OBP-09005  | Entity not found                 | Invalid entityId                |
| OBP-09006  | Operation not allowed            | Data exists, cannot delete      |
| OBP-09007  | Validation failure               | Data validation failed          |
| OBP-09008  | DynamicEndpoint exists           | Duplicate endpoint              |
| OBP-09009  | DynamicEndpoint not found        | Invalid DYNAMIC_ENDPOINT_ID     |
| OBP-09010  | Invalid user for DynamicEntity   | Not the creator                 |
| OBP-09011  | Invalid user for DynamicEndpoint | Not the creator                 |
| OBP-09013  | Invalid Swagger JSON             | DynamicEndpoint Swagger invalid |
| OBP-09014  | Invalid request payload          | JSON doesn't match validation   |
| OBP-09015  | Dynamic data not found           | Invalid data reference          |
| OBP-09016  | Duplicate query parameters       | Query params must be unique     |
| OBP-09017  | Duplicate header keys            | Header keys must be unique      |

#### General Messages (OBP-10XXX)

| Error Code | Message                   | Description                 |
| ---------- | ------------------------- | --------------------------- |
| OBP-10001  | Incorrect JSON format     | JSON syntax error           |
| OBP-10002  | Invalid number            | Cannot convert to number    |
| OBP-10003  | Invalid ISO currency code | Not a valid 3-letter code   |
| OBP-10004  | FX currency not supported | Invalid currency pair       |
| OBP-10005  | Invalid date format       | Cannot parse date           |
| OBP-10006  | Invalid currency value    | Currency value invalid      |
| OBP-10007  | Incorrect role name       | Role name invalid           |
| OBP-10008  | Cannot transform JSON     | JSON to model failed        |
| OBP-10009  | Cannot save resource      | Save/update failed          |
| OBP-10010  | Not implemented           | Feature not implemented     |
| OBP-10011  | Invalid future date       | Date must be in future      |
| OBP-10012  | Maximum limit exceeded    | Max value is 10000          |
| OBP-10013  | Empty box                 | Attempted to open empty box |
| OBP-10014  | Cannot decrypt property   | Decryption failed           |
| OBP-10015  | Allowed values            | Invalid value provided      |
| OBP-10016  | Invalid filter parameters | URL filter incorrect        |
| OBP-10017  | Incorrect URL format      | URL format invalid          |
| OBP-10018  | Too many requests         | Rate limit exceeded         |
| OBP-10019  | Invalid boolean           | Cannot convert to boolean   |
| OBP-10020  | Incorrect JSON            | JSON content invalid        |
| OBP-10021  | Invalid connector name    | Connector name incorrect    |
| OBP-10022  | Invalid connector method  | Method name incorrect       |
| OBP-10023  | Sort direction error      | Use DESC or ASC             |
| OBP-10024  | Invalid offset            | Must be positive integer    |
| OBP-10025  | Invalid limit             | Must be >= 1                |
| OBP-10026  | Date format error         | Wrong date string format    |
| OBP-10028  | Invalid anon parameter    | Use TRUE or FALSE           |
| OBP-10029  | Invalid duration          | Must be positive integer    |
| OBP-10030  | SCA method not defined    | No SCA method configured    |
| OBP-10031  | Invalid outbound mapping  | JSON structure invalid      |
| OBP-10032  | Invalid inbound mapping   | JSON structure invalid      |
| OBP-10033  | Invalid IBAN              | IBAN format incorrect       |
| OBP-10034  | Invalid URL parameters    | URL params invalid          |
| OBP-10035  | Invalid JSON value        | JSON value incorrect        |
| OBP-10036  | Invalid is_deleted        | Use TRUE or FALSE           |
| OBP-10037  | Invalid HTTP method       | HTTP method incorrect       |
| OBP-10038  | Invalid HTTP protocol     | Protocol incorrect          |
| OBP-10039  | Incorrect trigger name    | Trigger name invalid        |
| OBP-10040  | Service too busy          | Try again later             |
| OBP-10041  | Invalid locale            | Unsupported locale          |
| OBP-10050  | Cannot create FX currency | FX creation failed          |
| OBP-10051  | Invalid log level         | Log level invalid           |
| OBP-10404  | 404 Not Found             | URI not found               |
| OBP-10405  | Resource does not exist   | Resource not found          |

#### Authentication/Authorization (OBP-20XXX)

| Error Code | Message                          | Description                   |
| ---------- | -------------------------------- | ----------------------------- |
| OBP-20001  | User not logged in               | Authentication required       |
| OBP-20002  | DirectLogin missing parameters   | Required params missing       |
| OBP-20003  | DirectLogin invalid token        | Token invalid or expired      |
| OBP-20004  | Invalid login credentials        | Username/password wrong       |
| OBP-20005  | User not found by ID             | Invalid USER_ID               |
| OBP-20006  | User missing roles               | Insufficient entitlements     |
| OBP-20007  | User not found by email          | Email not found               |
| OBP-20008  | Invalid consumer key             | Consumer key invalid          |
| OBP-20009  | Invalid consumer credentials     | Credentials incorrect         |
| OBP-20010  | Value too long                   | Value exceeds limit           |
| OBP-20011  | Invalid characters               | Invalid chars in value        |
| OBP-20012  | Invalid DirectLogin parameters   | Parameters incorrect          |
| OBP-20013  | Account locked                   | User account locked           |
| OBP-20014  | Invalid consumer ID              | Invalid CONSUMER_ID           |
| OBP-20015  | No permission to update consumer | Not the creator               |
| OBP-20016  | Unexpected login error           | Login error occurred          |
| OBP-20017  | No view access                   | No access to VIEW_ID          |
| OBP-20018  | Invalid redirect URL             | Internal redirect invalid     |
| OBP-20019  | No owner view                    | User lacks owner view         |
| OBP-20020  | Invalid custom view format       | Must start with \_            |
| OBP-20021  | System views immutable           | Cannot modify system views    |
| OBP-20022  | View permission denied           | View doesn't permit access    |
| OBP-20023  | Consumer missing roles           | Insufficient consumer roles   |
| OBP-20024  | Consumer not found               | Invalid CONSUMER_ID           |
| OBP-20025  | Scope not found                  | Invalid SCOPE_ID              |
| OBP-20026  | Consumer lacks scope             | Missing SCOPE_ID              |
| OBP-20027  | User not found                   | Provider/username not found   |
| OBP-20028  | GatewayLogin missing params      | Parameters missing            |
| OBP-20029  | GatewayLogin error               | Unknown error                 |
| OBP-20030  | Gateway host missing             | Property not defined          |
| OBP-20031  | Gateway whitelist                | Not allowed address           |
| OBP-20040  | Gateway JWT invalid              | JWT corrupted                 |
| OBP-20041  | Cannot extract JWT               | JWT extraction failed         |
| OBP-20042  | No need to call CBS              | CBS call unnecessary          |
| OBP-20043  | Cannot find user                 | User not found                |
| OBP-20044  | Cannot get CBS token             | CBS token failed              |
| OBP-20045  | Cannot get/create user           | User operation failed         |
| OBP-20046  | No JWT for response              | JWT unavailable               |
| OBP-20047  | Insufficient grant permission    | Cannot grant view access      |
| OBP-20048  | Insufficient revoke permission   | Cannot revoke view access     |
| OBP-20049  | Source view less permission      | Fewer permissions than target |
| OBP-20050  | Not super admin                  | User not super admin          |
| OBP-20051  | Elasticsearch index not found    | ES index missing              |
| OBP-20052  | Result set too small             | Privacy threshold             |
| OBP-20053  | ES query body empty              | Query cannot be empty         |
| OBP-20054  | Invalid amount                   | Amount value invalid          |
| OBP-20055  | Missing query params             | Required params missing       |
| OBP-20056  | Elasticsearch disabled           | ES not enabled                |
| OBP-20057  | User not found by userId         | Invalid userId                |
| OBP-20058  | Consumer disabled                | Consumer is disabled          |
| OBP-20059  | Cannot assign account access     | Assignment failed             |
| OBP-20060  | No read access                   | User lacks view access        |
| OBP-20062  | Frequency per day error          | Invalid frequency value       |
| OBP-20063  | Frequency must be one            | One-off requires freq=1       |
| OBP-20064  | User deleted                     | User is deleted               |
| OBP-20065  | Cannot get/create DAuth user     | DAuth user failed             |
| OBP-20066  | DAuth missing parameters         | Parameters missing            |
| OBP-20067  | DAuth unknown error              | Unknown DAuth error           |
| OBP-20068  | DAuth host missing               | Property not defined          |
| OBP-20069  | DAuth whitelist                  | Not allowed address           |
| OBP-20070  | No DAuth JWT                     | JWT unavailable               |
| OBP-20071  | DAuth JWT invalid                | JWT corrupted                 |
| OBP-20072  | Invalid DAuth header             | Header format wrong           |
| OBP-20079  | Invalid provider URL             | Provider mismatch             |
| OBP-20080  | Invalid auth header              | Header format unsupported     |
| OBP-20081  | User attribute not found         | Invalid USER_ATTRIBUTE_ID     |
| OBP-20082  | Missing DirectLogin header       | Header missing                |
| OBP-20083  | Invalid DirectLogin header       | Missing DirectLogin word      |
| OBP-20084  | Cannot grant system view         | Insufficient permissions      |
| OBP-20085  | Cannot grant custom view         | Permission denied             |
| OBP-20086  | Cannot revoke system view        | Insufficient permissions      |
| OBP-20087  | Cannot revoke custom view        | Permission denied             |
| OBP-20088  | Consent access empty             | Access must be requested      |
| OBP-20089  | Recurring indicator invalid      | Must be false for allAccounts |
| OBP-20090  | Frequency invalid                | Must be 1 for allAccounts     |
| OBP-20091  | Invalid availableAccounts        | Must be 'allAccounts'         |
| OBP-20101  | Not super admin or missing role  | Admin check failed            |
| OBP-20102  | Cannot get/create user           | User operation failed         |
| OBP-20103  | Invalid user provider            | Provider invalid              |
| OBP-20104  | User not found                   | Provider/ID not found         |
| OBP-20105  | Balance not found                | Invalid BALANCE_ID            |

#### OAuth 2.0 (OBP-202XX)

| Error Code | Message                       | Description               |
| ---------- | ----------------------------- | ------------------------- |
| OBP-20200  | Application not identified    | Cannot identify app       |
| OBP-20201  | OAuth2 not allowed            | OAuth2 disabled           |
| OBP-20202  | Cannot verify JWT             | JWT verification failed   |
| OBP-20203  | No JWKS URL                   | JWKS URL missing          |
| OBP-20204  | Bad JWT                       | JWT error                 |
| OBP-20205  | Parse error                   | Parsing failed            |
| OBP-20206  | Bad JOSE                      | JOSE exception            |
| OBP-20207  | JOSE exception                | Internal JOSE error       |
| OBP-20208  | Cannot match issuer/JWKS      | Issuer/JWKS mismatch      |
| OBP-20209  | Token has no consumer         | Consumer not linked       |
| OBP-20210  | Certificate mismatch          | Different certificate     |
| OBP-20211  | OTP expired                   | One-time password expired |
| OBP-20213  | Token endpoint auth forbidden | Auth method unsupported   |
| OBP-20214  | OAuth2 not recognized         | Token not recognized      |
| OBP-20215  | Token validation error        | Validation problem        |
| OBP-20216  | Invalid OTP                   | One-time password invalid |

#### Headers (OBP-2025X)

| Error Code | Message                   | Description              |
| ---------- | ------------------------- | ------------------------ |
| OBP-20250  | Authorization ambiguity   | Ambiguous auth headers   |
| OBP-20251  | Missing mandatory headers | Required headers missing |
| OBP-20252  | Empty request headers     | Null/empty not allowed   |
| OBP-20253  | Invalid UUID              | Must be UUID format      |
| OBP-20254  | Invalid Signature header  | Signature header invalid |
| OBP-20255  | Request ID already used   | Duplicate request ID     |
| OBP-20256  | Invalid Consent-Id usage  | Header misuse            |
| OBP-20257  | Invalid RFC 7231 date     | Date format wrong        |

#### X.509 Certificates (OBP-203XX)

| Error Code | Message                    | Description                   |
| ---------- | -------------------------- | ----------------------------- |
| OBP-20300  | PEM certificate issue      | Certificate error             |
| OBP-20301  | Parsing failed             | Cannot parse PEM              |
| OBP-20302  | Certificate expired        | Cert is expired               |
| OBP-20303  | Certificate not yet valid  | Cert not active yet           |
| OBP-20304  | No RSA public key          | RSA key not found             |
| OBP-20305  | No EC public key           | EC key not found              |
| OBP-20306  | No certificate             | Cert not in header            |
| OBP-20307  | Action not allowed         | Insufficient PSD2 role        |
| OBP-20308  | No PSD2 roles              | PSD2 roles missing            |
| OBP-20309  | No public key              | Public key missing            |
| OBP-20310  | Cannot verify signature    | Signature verification failed |
| OBP-20311  | Request not signed         | Signature missing             |
| OBP-20312  | Cannot validate public key | Key validation failed         |

#### OpenID Connect (OBP-204XX)

| Error Code | Message                  | Description             |
| ---------- | ------------------------ | ----------------------- |
| OBP-20400  | Cannot exchange code     | Token exchange failed   |
| OBP-20401  | Cannot save OIDC user    | User save failed        |
| OBP-20402  | Cannot save OIDC token   | Token save failed       |
| OBP-20403  | Invalid OIDC state       | State parameter invalid |
| OBP-20404  | Cannot handle OIDC data  | Data handling failed    |
| OBP-20405  | Cannot validate ID token | ID token invalid        |

#### Resources (OBP-30XXX)

| Error Code | Message                                 | Description                |
| ---------- | --------------------------------------- | -------------------------- |
| OBP-30001  | Bank not found                          | Invalid BANK_ID            |
| OBP-30002  | Customer not found                      | Invalid CUSTOMER_NUMBER    |
| OBP-30003  | Account not found                       | Invalid ACCOUNT_ID         |
| OBP-30004  | Counterparty not found                  | Invalid account reference  |
| OBP-30005  | View not found                          | Invalid VIEW_ID            |
| OBP-30006  | Customer number exists                  | Duplicate customer number  |
| OBP-30007  | Customer already exists                 | User already linked        |
| OBP-30008  | User customer link not found            | Link not found             |
| OBP-30009  | ATM not found                           | Invalid ATM_ID             |
| OBP-30010  | Branch not found                        | Invalid BRANCH_ID          |
| OBP-30011  | Product not found                       | Invalid PRODUCT_CODE       |
| OBP-30012  | Counterparty not found                  | Invalid IBAN               |
| OBP-30013  | Counterparty not beneficiary            | Not a beneficiary          |
| OBP-30014  | Counterparty exists                     | Duplicate counterparty     |
| OBP-30015  | Cannot create branch                    | Insert failed              |
| OBP-30016  | Cannot update branch                    | Update failed              |
| OBP-30017  | Counterparty not found                  | Invalid COUNTERPARTY_ID    |
| OBP-30018  | Bank account not found                  | Invalid BANK_ID/ACCOUNT_ID |
| OBP-30019  | Consumer not found                      | Invalid CONSUMER_ID        |
| OBP-30020  | Cannot create bank                      | Insert failed              |
| OBP-30021  | Cannot update bank                      | Update failed              |
| OBP-30022  | No view permission                      | Permission missing         |
| OBP-30023  | Cannot update consumer                  | Update failed              |
| OBP-30024  | Cannot create consumer                  | Insert failed              |
| OBP-30025  | Cannot create user link                 | Link creation failed       |
| OBP-30026  | Consumer key exists                     | Duplicate key              |
| OBP-30027  | No account holders                      | Holders not found          |
| OBP-30028  | Cannot create ATM                       | Insert failed              |
| OBP-30029  | Cannot update ATM                       | Update failed              |
| OBP-30030  | Cannot create product                   | Insert failed              |
| OBP-30031  | Cannot update product                   | Update failed              |
| OBP-30032  | Cannot create card                      | Insert failed              |
| OBP-30033  | Cannot update card                      | Update failed              |
| OBP-30034  | ViewId not supported                    | Invalid VIEW_ID            |
| OBP-30035  | User customer link not found            | Link not found             |
| OBP-30036  | Cannot create counterparty metadata     | Insert failed              |
| OBP-30037  | Counterparty metadata not found         | Metadata missing           |
| OBP-30038  | Cannot create FX rate                   | Insert failed              |
| OBP-30039  | Cannot update FX rate                   | Update failed              |
| OBP-30040  | Unknown FX rate error                   | FX error                   |
| OBP-30041  | Checkbook order not found               | Order not found            |
| OBP-30042  | Cannot get top APIs                     | Database error             |
| OBP-30043  | Cannot get aggregate metrics            | Database error             |
| OBP-30044  | Default bank ID not set                 | Property missing           |
| OBP-30045  | Cannot get top consumers                | Database error             |
| OBP-30046  | Customer not found                      | Invalid CUSTOMER_ID        |
| OBP-30047  | Cannot create webhook                   | Insert failed              |
| OBP-30048  | Cannot get webhooks                     | Retrieval failed           |
| OBP-30049  | Cannot update webhook                   | Update failed              |
| OBP-30050  | Webhook not found                       | Invalid webhook ID         |
| OBP-30051  | Cannot create customer                  | Insert failed              |
| OBP-30052  | Cannot check customer                   | Check failed               |
| OBP-30053  | Cannot create user auth context         | Insert failed              |
| OBP-30054  | Cannot update user auth context         | Update failed              |
| OBP-30055  | User auth context not found             | Invalid USER_ID            |
| OBP-30056  | User auth context not found             | Invalid context ID         |
| OBP-30057  | User auth context update not found      | Update not found           |
| OBP-30058  | Cannot update customer                  | Update failed              |
| OBP-30059  | Card not found                          | Card not found             |
| OBP-30060  | Card exists                             | Duplicate card             |
| OBP-30061  | Card attribute not found                | Invalid attribute ID       |
| OBP-30062  | Parent product not found                | Invalid parent code        |
| OBP-30063  | Cannot grant account access             | Grant failed               |
| OBP-30064  | Cannot revoke account access            | Revoke failed              |
| OBP-30065  | Cannot find account access              | Access not found           |
| OBP-30066  | Cannot get accounts                     | Retrieval failed           |
| OBP-30067  | Transaction not found                   | Invalid TRANSACTION_ID     |
| OBP-30068  | Transaction refunded                    | Already refunded           |
| OBP-30069  | Customer attribute not found            | Invalid attribute ID       |
| OBP-30070  | Transaction attribute not found         | Invalid attribute ID       |
| OBP-30071  | Attribute not found                     | Invalid definition ID      |
| OBP-30072  | Cannot create counterparty              | Insert failed              |
| OBP-30073  | Account not found                       | Invalid routing            |
| OBP-30074  | Account not found                       | Invalid IBAN               |
| OBP-30075  | Account routing not found               | Routing invalid            |
| OBP-30076  | Account not found                       | Invalid ACCOUNT_ID         |
| OBP-30077  | Cannot create OAuth2 consumer           | Insert failed              |
| OBP-30078  | Transaction request attribute not found | Invalid attribute ID       |
| OBP-30079  | API collection not found                | Collection missing         |
| OBP-30080  | Cannot create API collection            | Insert failed              |
| OBP-30081  | Cannot delete API collection            | Delete failed              |
| OBP-30082  | API collection endpoint not found       | Endpoint missing           |
| OBP-30083  | Cannot create endpoint                  | Insert failed              |
| OBP-30084  | Cannot delete endpoint                  | Delete failed              |
| OBP-30085  | Endpoint exists                         | Duplicate endpoint         |
| OBP-30086  | Collection exists                       | Duplicate collection       |
| OBP-30087  | Double entry transaction not found      | Transaction missing        |
| OBP-30088  | Invalid auth context key                | Key invalid                |
| OBP-30089  | Cannot update ATM languages             | Update failed              |
| OBP-30091  | Cannot update ATM currencies            | Update failed              |
| OBP-30092  | Cannot update ATM accessibility         | Update failed              |
| OBP-30093  | Cannot update ATM services              | Update failed              |
| OBP-30094  | Cannot update ATM notes                 | Update failed              |
| OBP-30095  | Cannot update ATM categories            | Update failed              |
| OBP-30096  | Cannot create endpoint tag              | Insert failed              |
| OBP-30097  | Cannot update endpoint tag              | Update failed              |
| OBP-30098  | Unknown endpoint tag error              | Tag error                  |
| OBP-30099  | Endpoint tag not found                  | Invalid tag ID             |
| OBP-30100  | Endpoint tag exists                     | Duplicate tag              |
| OBP-30101  | Meetings not supported                  | Feature disabled           |
| OBP-30102  | Meeting API key missing                 | Key not configured         |
| OBP-30103  | Meeting secret missing                  | Secret not configured      |
| OBP-30104  | Meeting not found                       | Meeting missing            |
| OBP-30105  | Invalid balance currency                | Currency invalid           |
| OBP-30106  | Invalid balance amount                  | Amount invalid             |
| OBP-30107  | Invalid user ID                         | USER_ID invalid            |
| OBP-30108  | Invalid account type                    | Type invalid               |
| OBP-30109  | Initial balance must be zero            | Must be 0                  |
| OBP-30110  | Invalid account ID format               | Format invalid             |
| OBP-30111  | Invalid bank ID format                  | Format invalid             |
| OBP-30112  | Invalid initial balance                 | Not a number               |
| OBP-30113  | Invalid customer bank                   | Wrong bank                 |
| OBP-30114  | Invalid account routings                | Routing invalid            |
| OBP-30115  | Account routing exists                  | Duplicate routing          |
| OBP-30116  | Invalid payment system                  | Name invalid               |
| OBP-30117  | Product fee not found                   | Invalid fee ID             |
| OBP-30118  | Cannot create product fee               | Insert failed              |
| OBP-30119  | Cannot update product fee               | Update failed              |
| OBP-30120  | Cannot delete ATM                       | Delete failed              |
| OBP-30200  | Card not found                          | Invalid CARD_NUMBER        |
| OBP-30201  | Agent not found                         | Invalid AGENT_ID           |
| OBP-30202  | Cannot create agent                     | Insert failed              |
| OBP-30203  | Cannot update agent                     | Update failed              |
| OBP-30204  | Customer account link not found         | Link missing               |
| OBP-30205  | Entitlement is bank role                | Need bank_id               |
| OBP-30206  | Entitlement is system role              | bank_id must be empty      |
| OBP-30207  | Invalid password format                 | Password too weak          |
| OBP-30208  | Account ID exists                       | Duplicate ACCOUNT_ID       |
| OBP-30209  | Insufficient auth for branch            | Missing role               |
| OBP-30210  | Insufficient auth for bank              | Missing role               |
| OBP-30211  | Invalid connector                       | Invalid CONNECTOR          |
| OBP-30212  | Entitlement not found                   | Invalid entitlement ID     |
| OBP-30213  | User lacks entitlement                  | Missing ENTITLEMENT_ID     |
| OBP-30214  | Entitlement request exists              | Duplicate request          |
| OBP-30215  | Entitlement request not found           | Request missing            |
| OBP-30216  | Entitlement exists                      | Duplicate entitlement      |
| OBP-30217  | Cannot add entitlement request          | Insert failed              |
| OBP-30218  | Insufficient auth to delete             | Missing role               |
| OBP-30219  | Cannot delete entitlement               | Delete failed              |
| OBP-30220  | Cannot grant entitlement                | Grant failed               |
| OBP-30221  | Cannot grant - grantor issue            | Insufficient privileges    |
| OBP-30222  | Counterparty not found                  | Invalid routings           |
| OBP-30223  | Account already linked                  | Customer link exists       |
| OBP-30224  | Cannot create link                      | Link creation failed       |
| OBP-30225  | Link not found                          | Invalid link ID            |
| OBP-30226  | Cannot get links                        | Retrieval failed           |
| OBP-30227  | Cannot update link                      | Update failed              |
| OBP-30228  | Cannot delete link                      | Delete failed              |
| OBP-30229  | Cannot get consent                      | Implicit SCA failed        |
| OBP-30250  | Cannot create system view               | Insert failed              |
| OBP-30251  | Cannot delete system view               | Delete failed              |
| OBP-30252  | System view not found                   | Invalid VIEW_ID            |
| OBP-30253  | Cannot update system view               | Update failed              |
| OBP-30254  | System view exists                      | Duplicate view             |
| OBP-30255  | Empty view name                         | Name required              |
| OBP-30256  | Cannot delete custom view               | Delete failed              |
| OBP-30257  | Cannot find custom view                 | View missing               |
| OBP-30258  | System view cannot be public            | Not allowed                |
| OBP-30259  | Cannot create custom view               | Insert failed              |
| OBP-30260  | Cannot update custom view               | Update failed              |
| OBP-30261  | Cannot create counterparty limit        | Insert failed              |
| OBP-30262  | Cannot update counterparty limit        | Update failed              |
| OBP-30263  | Counterparty limit not found            | Limit missing              |
| OBP-30264  | Counterparty limit exists               | Duplicate limit            |
| OBP-30265  | Cannot delete limit                     | Delete failed              |
| OBP-30266  | Custom view exists                      | Duplicate view             |
| OBP-30267  | User lacks permission                   | Permission missing         |
| OBP-30268  | Limit validation error                  | Validation failed          |
| OBP-30269  | Account number ambiguous                | Multiple matches           |
| OBP-30270  | Invalid account number                  | Number invalid             |
| OBP-30271  | Account not found                       | Invalid routings           |
| OBP-30300  | Tax residence not found                 | Invalid residence ID       |
| OBP-30310  | Customer address not found              | Invalid address ID         |
| OBP-30311  | Account application not found           | Invalid application ID     |
| OBP-30312  | Resource user not found                 | Invalid USER_ID            |
| OBP-30313  | Missing userId and customerId           | Both missing               |
| OBP-30314  | Application already accepted            | Already processed          |
| OBP-30315  | Cannot update status                    | Update failed              |
| OBP-30316  | Cannot create application               | Insert failed              |
| OBP-30317  | Cannot delete counterparty              | Delete failed              |
| OBP-30318  | Cannot delete metadata                  | Delete failed              |
| OBP-30319  | Cannot update label                     | Update failed              |
| OBP-30320  | Cannot get product                      | Retrieval failed           |
| OBP-30321  | Cannot get product tree                 | Retrieval failed           |
| OBP-30323  | Cannot get charge value                 | Retrieval failed           |
| OBP-30324  | Cannot get charges                      | Retrieval failed           |
| OBP-30325  | Agent account link not found            | Link missing               |
| OBP-30326  | Agents not found                        | No agents                  |
| OBP-30327  | Cannot create agent link                | Insert failed              |
| OBP-30328  | Agent number exists                     | Duplicate number           |
| OBP-30329  | Cannot get agent links                  | Retrieval failed           |
| OBP-30330  | Agent not beneficiary                   | Not confirmed              |
| OBP-30331  | Invalid entitlement name                | Name invalid               |

| OBP-

### 15.5 Useful API Endpoints Reference

**System Information:**

```
GET  /obp/v5.1.0/root                           # API version info
GET  /obp/v5.1.0/rate-limiting                  # Rate limit status
GET  /obp/v5.1.0/connector-loopback            # Connector health
GET  /obp/v5.1.0/database/info                 # Database info
```

**Authentication:**

```
POST /obp/v6.0.0/my/logins/direct              # Direct login
GET  /obp/v5.1.0/users/current                 # Current user
GET  /obp/v5.1.0/my/spaces                     # User banks
```

**Account Operations:**

```
GET  /obp/v5.1.0/banks                         # List banks
GET  /obp/v5.1.0/banks/BANK_ID/accounts/private  # User accounts
GET  /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/account
POST /obp/v5.1.0/banks/BANK_ID/accounts       # Create account
```

**Transaction Operations:**

```
GET  /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transactions
POST /obp/v5.1.0/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/TYPE/transaction-requests
```

**Admin Operations:**

```
GET  /obp/v5.1.0/management/metrics            # API metrics
GET  /obp/v5.1.0/management/consumers          # List consumers
POST /obp/v5.1.0/users/USER_ID/entitlements   # Grant role
GET  /obp/v5.1.0/users                         # List users
```

### 15.8 Resources and Links

**Official Resources:**

- Website: https://www.openbankproject.com
- GitHub: https://github.com/OpenBankProject
- API Sandbox: https://apisandbox.openbankproject.com
- API Explorer II: https://apiexplorer-ii-sandbox.openbankproject.com

**Standards:**

- Berlin Group: https://www.berlin-group.org
- UK Open Banking: https://www.openbanking.org.uk
- PSD2: https://ec.europa.eu/info/law/payment-services-psd-2-directive-eu-2015-2366_en
- FAPI: https://openid.net/wg/fapi/
- Open Bank Project: https://apiexplorer-ii-sandbox.openbankproject.com

**Community:**

- RocketChat: https://chat.openbankproject.com
- Twitter: @openbankproject

**Support:**

- Issues: https://github.com/OpenBankProject/OBP-API/issues
- Email: contact@tesobe.com
- Commercial Support: https://www.tesobe.com

### 15.9 Version History

**Major Releases:**

- v6.0.0 (2025) - ABAC (Attribute-Based Access Control), User Attributes, Personal Data, JSON Schema Message Docs, Blockchain transactions (Cardano/Ethereum)
- v5.1.0 (2024) - Enhanced OIDC, Dynamic endpoints
- v5.0.0 (2022) - Major refactoring, Performance improvements
- v4.0.0 (2022) - Berlin Group, UK Open Banking support
- v3.1.0 (2020) - Rate limiting, Webhooks
- v3.0.0 (2020) - OAuth 2.0, OIDC support
- v2.2.0 (2018) - Consent management
- v2.0.0 (2017) - API standardization
- v1.4.0 (2016) - Early Release

**Status Definitions:**

- **STABLE:** Production-ready, guaranteed backward compatibility
- **DRAFT:** Under development, may change
- **BLEEDING-EDGE:** Latest features, experimental
- **DEPRECATED:** No longer maintained

---

## Conclusion

For the latest updates visit Open Bank Project GitHub or contact TESOBE.
**This Document Version:** 0.7.0
**Last Updated:** November 2026
**Maintained By:** TESOBE GmbH
**License:** AGPL V3
