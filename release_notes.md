# Release Notes

### Most recent changes at top of file
```
Date          Commit        Action
30/12/2026    TBD           CHANGED: v6.0.0 aggregate metrics, for CLIENTS. GET /management/aggregate-metrics (v6.0.0)
                            no longer returns error_count and percentile_95_response_time, which were added on
                            26/12/2026. Its answer is the same as before that change again.
                            ADDED: GET /management/aggregate-metrics/errors-and-response-times (v6.0.0) returns
                            error_count and percentile_95_response_time for the same calls. It takes the same filters
                            and requires the Role CanReadAggregateMetrics. It is a separate endpoint because it puts
                            every call in order of duration, which made aggregate metrics take several times longer.
30/12/2026    TBD           CHANGED: OBP-API no longer creates the OIDC views v_oidc_users, v_oidc_clients and
                            v_oidc_admin_clients, for OPERATORS. OBP-OIDC checks users and clients through OBP-API's
                            endpoints by default, and the OBP Keycloak provider always does, so neither needs them.
                            FIXED: a database whose OIDC views were made by the scripts in
                            obp-api/src/main/scripts/sql/OIDC stopped OBP-API at start with "cannot change data type
                            of view column username from character varying(100) to text".
                            OPERATORS: views a database already has are left as they are, with their GRANTs. An
                            OBP-OIDC that still reads the database (USE_VERIFY_ENDPOINTS=false) keeps working. For a
                            new database it needs the views made by hand, with those scripts.
26/12/2026    TBD           CHANGED: the challenge threshold for payments in ETH, ADA or lovelace, for OPERATORS. OBP
                            no longer uses a fixed threshold of 10000 ETH or 10000000000000 lovelace for them. The
                            threshold in transactionRequests_challenge_threshold_UPPERCASETYPE is converted with the
                            bank's exchange rate, as for any other currency. When there is no exchange rate, the
                            threshold is 0, so every such payment gets a challenge.
                            New optional props transactionRequests_challenge_threshold_UPPERCASETYPE_IN_CURRENCY set
                            a threshold in the currency of the payment, which needs no exchange rate, for example
                            transactionRequests_challenge_threshold_ETH_SEND_TRANSACTION_IN_ETH=1 or
                            transactionRequests_challenge_threshold_CARDANO_IN_LOVELACE=1000000.
26/12/2026    TBD           ADDED: v6.0.0 figures for supervisory reporting, for CLIENTS that report on each participant.
                            1. GET /management/aggregate-metrics (v6.0.0 only) now also returns error_count, the calls
                               answered with HTTP status 400 or above, and percentile_95_response_time. The v3.0.0 and
                               v5.1.0 answers are unchanged.
                            2. New GET /management/aggregate-metrics/consumers gives one row for each Consumer that
                               made calls in a date range: consumer_id, count, error_count, average_response_time and
                               percentile_95_response_time. It takes the filters of aggregate metrics and requires the
                               Role CanReadAggregateMetrics.
                            3. New GET /management/consents/counts gives one row for each Consumer: consents_created,
                               consents_revoked and consents_expired in a date range. It requires the new Role
                               CanGetConsentCounts.
                            All three keep one call to aggregate_metrics_max_days days (default 31); a longer range
                            gives HTTP 400 with OBP-10069. No new props.
26/12/2026    TBD           ADDED: v6.0.0 GET /regulated-entities/REGULATED_ENTITY_ID/jwks, for CLIENTS. It returns the
                            current public keys of a Regulated Entity as a JSON Web Key Set (JWKS), built from the
                            certificates the entity holds. Anyone can call it, without logging in. Each key carries
                            its certificate in x5c, and its kid and x5t#S256 are the SHA-256 thumbprint of the
                            certificate. During a renewal the key set holds the old and the new key. An entity with
                            no current certificate gives an empty key set, and an unknown entity gives HTTP 404 with
                            OBP-34100. No new Role and no new props.
24/12/2026    TBD           CHANGED: OBP-API is built with Scala 3, and Liquibase now creates and changes the database
                            tables, for OPERATORS and DEVELOPERS. Lift Mapper and its Schemifier are gone: Doobie reads
                            and writes the rows, and the tables are described once in db/changelog/, from which
                            Liquibase writes the SQL for PostgreSQL, H2, MySQL, MariaDB, SQL Server and Oracle.
                            OPERATORS, before the first start on this version:
                            1. Back up the database. The first start adopts the existing tables, and going back to an
                               earlier version afterwards has not been tested.
                            2. Expect the first start to take longer. Liquibase checks every table and index, records
                               the ones that are already there, and creates what is missing. On a large database, new
                               indexes can take minutes, so allow for that in health checks.
                            3. The first start also removes rows that repeat a key which must be unique, keeping the
                               oldest row, so that the unique index can be created. These are the clean-ups that
                               earlier code migrations did on some databases.
                            Liquibase records each step in the table DATABASECHANGELOG, and whether it ran or found
                            its object already there. When several instances start against one database, one of them
                            changes the tables while the others wait, using DATABASECHANGELOGLOCK. If a start is killed
                            part-way, the next one carries on from where it stopped. If the next start waits for ever
                            on the lock, clear it: DELETE FROM DATABASECHANGELOGLOCK.
                            A bank that applies schema changes itself can set liquibase.enabled=false and run the
                            changelog with its own tools. Then nothing else creates the tables.
                            FIXED, compared with the first Scala 3 build: a database from a recent Scala 2 build could
                            stop at start with "could not create unique index dynamicdata_dynamicdataid" when two
                            Dynamic Entities held a record with the same id. Liquibase no longer recreates the three
                            old Dynamic Entity indexes that the newer ones replaced.
                            DEVELOPERS: a new table, column or index needs a new changelog step, with a precondition
                            that checks whether its object is already there. Never edit a step a database may have
                            run: Liquibase refuses to start when a step's checksum has changed. The table names are
                            unchanged, so existing databases need no renaming. See docs/SCALA_3.md.
23/12/2026    TBD           CHANGED: status and error code when a record does not exist, for CLIENTS. An unknown id now
                            answers HTTP 404 with the record's own code. It was HTTP 400 for bank attributes, product
                            attributes and regulated entities, and for Delete ABAC Rule. Mandates, mandate provisions, ABAC
                            rules and groups already answered 404, but without a code of their own.
                            CHANGED: a Berlin Group request that gives up waiting for a payment, consent or signing basket
                            another request has locked answers HTTP 409 with OBP-35073. It was HTTP 500.
                            CHANGED: a Berlin Group request that is refused because of its headers no longer uses up one of
                            the consent's daily accesses (frequencyPerDay).
                            CHANGED: Get Popular Endpoints widens the period to whole hours: from_date is moved back and
                            to_date forward to the hour.
                            OPERATORS: a consumer listed in sca_front_end_consumer_ids can now also read a Consent Request.
18/12/2026    TBD           FIXED: checking TPP signature certificates for revocation. With use_tpp_signature_revocation_list
                            on, which is the default, every signed Berlin Group request was refused with "Could not
                            determine revocation status", whether its certificate was good or revoked. OBP-API now
                            downloads each CA's revocation list (CRL) from the address in the certificate and keeps it
                            until the list's own next update date. If the CA cannot be reached, it keeps using the list
                            it has until that list expires. Requests without a signature certificate are not affected.
                            NEW PROPS, both optional:
                            tpp_signature_crl.refresh_interval_in_seconds (default 300): how often OBP-API asks the CA
                            for a newer list.
                            tpp_signature_crl.timeout_in_milliseconds (default 5000): how long one download may take.
                            OPERATORS: OBP-API must be able to reach the CRL addresses in the TPPs' certificates over
                            HTTP or HTTPS. If it cannot, and has no valid list kept, the request is refused with
                            OBP-20312. Set use_tpp_signature_revocation_list=false to switch the check off.
12/12/2026    TBD           CHANGED: cancelling a payment, for ADAPTERS. When the PSU has authorised the cancellation
                            of a booked payment, OBP-API asks the bank to carry it out, with the new connector method
                            confirmPaymentCancellation. Please add it to your adapter: the stored procedure
                            obp_confirm_payment_cancellation, or the message or path of the same name for RabbitMQ,
                            gRPC, REST and Akka. Until then no such cancellation succeeds. A database without the
                            procedure answers the PSU OBP-50224: the payment is not cancelled. An adapter that
                            does not answer gives OBP-50225: the outcome is unknown.
                            With connector=star and no method routing of its own, confirmPaymentCancellation goes to
                            the connector that cancelPaymentV400 is routed to.
                            OBP-50226 is new: the bank has cancelled the payment, but OBP could not save its status.
                            CHANGED: a request that waits for a payment, consent or signing basket another request
                            has locked gives up after 10 seconds and asks the caller to try again.
                            Only a few requests wait for the same one, the others are asked to try again at once.
                            CHANGED: Berlin Group v1.3 payments, for TPPs. DELETE of a payment that cannot be
                            cancelled answers HTTP 405 with the code CANCELLATION_INVALID. Before, it answered HTTP
                            400 with the code "400". The text still begins with OBP-40023.
                            The answer to a payment initiation has no scaStatus link, because no authorisation
                            exists yet. Its self and status links name the payment service and product of the
                            request. Before, self always named payments/sepa-credit-transfers, and status always
                            named payments and left the product out.
                            OPERATORS: give all replicas on one database the same api_instance_id, because the Redis
                            keys begin with it. A scheduled job now keeps its lock by writing to it every minute. The
                            lock of a process that was killed is removed after 15 minutes, whatever its instance id.
                            FIXED: an ID token without azp is accepted again when its audience is a single client id.
12/12/2026    TBD           FIXED: on SQL Server the indexes authuser_username_provider and
                            mappeduserauthcontext_muserid_mkey_createdat are unique again. Two migrations had created
                            them again without UNIQUE. The new migration restoreUniqueIndexesOnSqlServer repairs a
                            database they have already run on. It needs migration_scripts.enabled=true, and
                            migration_scripts.execute_all=true or its name in list_of_migration_scripts_to_execute.
                            OPERATORS: if a table holds rows with the same key, the migration changes nothing in it.
                            OBP-API still starts, and the error log and the table migrationscriptlog name the keys.
                            Remove or change the extra rows; the next start then makes the index unique.
10/11/2026    TBD           REMOVED: endpoint auth modes (authMode: UserOnly, ApplicationOnly, UserXORApplication,
                            UserAndApplication). Who is acting on each request now decides where a Role comes from,
                            the same way on every endpoint. A person needs the Role as an Entitlement. An
                            application acting as itself needs it as a Scope on its Consumer.
                            An application acts as itself only if its Consumer is a Platform App and it calls with
                            no User or as its own client-credentials User (obp-oidc#client, or keycloak#client for a
                            Keycloak service account). OPERATORS: mark the applications that act as themselves as
                            Platform Apps, for example Bank-Node, Sentinel, and the Portal, API Manager and Cohort
                            for their own tokens. Without the mark their Scopes only work as a limit on people.
                            An application acting as itself is now let in on its Scope on every endpoint that needs
                            a Role, not only on the 73 that were UserXORApplication. Inline Role checks in handlers
                            follow the same rule. Consumer Account Access works on every endpoint of the granted
                            view.
                            Who may call an endpoint is now read from its error list only. OBP-20001 or a Role: a
                            User is required. OBP-20200 without OBP-20001: an identified application is required and
                            a User is optional. The 22 Berlin Group v1.3 and UK Open Banking v3.1 and v4.0.1 consent
                            and payment endpoints now list OBP-20200 in place of OBP-20001. Endpoints with a Role
                            called with no credentials answer 401 OBP-20001 again, not OBP-20200.
                            require_scopes_for_all_roles and require_scopes_for_listed_roles still make a person
                            also need the Scope on the Consumer they call through.
                            Dynamic Entities: auth_mode is removed from the v6.0.0 and v7.0.0 definition endpoints
                            and is no longer stored. A client that still sends it (or authMode, in the v4.0.0
                            format) is not refused: the field is ignored. The data endpoints work like static
                            endpoints with a Role, so a User is required. The old auth_mode column stays in existing
                            databases, unused.
                            v7.0.0 Get My Role: allowed_for_auth_modes is replaced by allowed (boolean). Glossary:
                            API.Endpoint Auth Modes is replaced by API.Entitlements and Scopes.
06/11/2026    TBD           FIXED: the consumer quota. A per-second limit held for only about half of each second:
                            Redis rounds TTL to the nearest second, so a 1-second counter read TTL 0 for its last
                            ~500 ms while still holding its count, and was treated as expired, letting every call
                            through. The quota script now decides on PTTL, and reports the X-Rate-Limit-Reset
                            rounded up, so a live counter never reads 0 (the headers were also missing in that
                            half-second). And a Consumer blocked with a limit of 0 is refused again while Redis is
                            unreachable, as before the single-script quota; other limits still fail open, now with
                            a warning per request instead of an error with a stack trace.
06/11/2026    TBD           ADDED: Consumer Account Access. A view of an account can be granted to a Consumer, as it
                            can to a User, so an application acting as itself (OAuth2 client credentials, its own
                            obp-oidc#client User) can use that view. v7.0.0 POST, GET and DELETE
                            /banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/consumer-account-access[/CONSUMER_ACCOUNT_
                            ACCESS_ID] grant, list and revoke it, with the same view permissions as granting a view to
                            a User (can_grant_access_to_views / can_grant_access_to_custom_views, and the revoke ones;
                            listing needs can_see_views_with_permissions_for_all_users); the grant records who gave
                            it. The owner view and public views can't be granted to a Consumer (400 OBP-30629); a
                            second grant is 409 OBP-30627; an unknown grant is 404 OBP-30628. The access counts only
                            for the Consumer's own client-credentials User, never for a person logging in through the
                            Consumer or a caller identified by Consumer Key alone, and only on endpoints whose auth
                            mode admits an application (ApplicationOnly, UserXORApplication). New table
                            consumer_account_access. Glossary: Consumer Account Access.
06/11/2026    TBD           CHANGED: v7.0.0 Create Transaction Request (OPEN_CORRIDOR_PROMISE) is UserXORApplication:
                            an application acting as itself may create the promise through a view its Consumer has
                            been given (Consumer Account Access). The Transaction Request records the Consumer, as
                            before. Called with no credentials at all it now answers 401 OBP-20200 (application not
                            identified) instead of 401 OBP-20001.
03/11/2026    TBD           CHANGED: the cascade-delete endpoints under /management/cascading are off by
                            default, behind the new prop allow_cascade_delete (default false). While it is
                            false they are not routed and not listed in the Resource Docs of any version,
                            so a request gets 404: DELETE /obp/v4.0.0/management/cascading/banks/BANK_ID,
                            .../accounts/ACCOUNT_ID, .../accounts/ACCOUNT_ID/transactions/TRANSACTION_ID,
                            .../products/PRODUCT_CODE and .../customers/CUSTOMER_ID. Set
                            allow_cascade_delete=true to keep using them. The prop is read at startup. The
                            Dynamic Entity cascade deletes are not affected.
01/11/2026    TBD           CHANGED: with consents.allowed false (the default) consents are now refused when they are
                            created, not only when they are used: every endpoint that creates a consent or a consent
                            request (OBP v3.1.0, v5.0.0, v5.1.0 and v6.0.0, Berlin Group v1.3, UK Open Banking v3.1 and
                            v4.0.1) answers 401 OBP-35007 first, before a challenge is sent or anything is stored.
                            Before, such consents were created (and could even be accepted) but could never be used.
01/11/2026    TBD           ADDED: OBP consents left INITIATED (their challenge never answered) are now rejected by
                            a new ConsentScheduler task, unfinishedObpConsents, once unchanged for
                            obp_unfinished_consents_time_in_seconds (default 21600, 6 hours). It runs every
                            obp_unfinished_consents_interval_in_seconds (default 593; 0 stops it) and notes the reason
                            on the consent. Before, an INITIATED OBP consent stayed INITIATED forever, so an app that
                            reuses a pending consent (as the Portal and other OBP-Frontend apps do for Opey) could be
                            stuck on one. Berlin Group consents already had the equivalent task.
01/11/2026    TBD           CHANGED: v7.0.0 Organisation is now Tenant: a customer of the operator of this OBP
                            instance, which belongs to no bank (banks will later name their Tenant). The endpoints
                            move from /banks/BANK_ID/organisations[/ORGANISATION_ID] to /tenants[/TENANT_ID]. JSON
                            field organisation_id becomes tenant_id; bank_id and organisation_type are gone. The
                            Roles become system Roles: CanCreateTenant, CanGetTenant, CanUpdateTenant,
                            CanDeleteTenant. REMOVED: Organisation members (/banks/BANK_ID/organisations/
                            ORGANISATION_ID/members[/USER_ID], GET /my/organisations), their four Roles and the
                            OrganisationMember table's use. Error codes OBP-30506..30513 keep their numbers with
                            Tenant wording; OBP-30553..30559 and OBP-30597 are gone. New table Tenant; the
                            migration renameOrganisationsToTenants copies the rows of Organisation (left in place,
                            unread) and moves the old Roles held at SYS or the empty bank id to the new system
                            Roles. This replaces moveOrganisationsIntoSpaces.
01/11/2026    TBD           CHANGED: Create Customer (v6.0.0 POST /banks/BANK_ID/customers) and Create User Customer
                            Link (v4.0.0 POST /banks/BANK_ID/user_customer_links) are UserXORApplication: an
                            application acting as itself may call them with CanCreateCustomer and
                            CanCreateUserCustomerLink as Scopes. Called with no credentials at all, Create User
                            Customer Link now answers 401 OBP-20200 (application not identified) instead of 401
                            OBP-20001.
01/11/2026    TBD           ADDED: v7.0.0 Send Email to Customer. POST /banks/BANK_ID/customers/CUSTOMER_ID/emails
                            queues a plain-text email (subject, text, optional reference) to one of the bank's
                            Customers, at the address on the Customer record, through the message outbox; the
                            address is never returned. Needs the new Role CanSendEmailToCustomerAtOneBank (or the
                            Scope, for an application acting as itself). Only a Customer of BANK_ID is emailed, and
                            not in a self-service bank (made with Create My Bank); at most
                            customer_emails.max_per_customer_per_day (default 20) per Customer in 24 hours. From:
                            customer_emails.sender_address, else mail.api.consumer.registered.sender.address.
                            MessageOutbox.enqueueEmail takes optional metadata.
31/10/2026    TBD           ADDED: v7.0.0 personal files and scan status. POST /banks/BANK_ID/my/files stores a
                            file in the caller's own name without a Role, attached to one of their own personal
                            Dynamic Entity records. Off unless the space is in files.personal.enabled_bank_ids;
                            needs the owner's email address validated (a User of another identity provider
                            needs only to have one); limited by
                            files.personal.allowed_media_types, files.personal.max_size_in_bytes,
                            files.personal.max_files_per_user and files.personal.max_total_bytes_per_user; never
                            public. Every file now has scan_status (pending, clean, rejected): personal files start
                            pending, files stored with CanCreateFileAtOneBank and existing files count as clean,
                            except in self-service banks (made with Create My Bank), where every file starts
                            pending. CHANGED: Create My Bank (POST /my/banks), still enabled by
                            self_service_bank_creation.limit > 0, is refused with OBP-30232 unless OBP stores banks
                            itself (the mapped connector, or star routing createOrUpdateBank to mapped), so a User
                            never creates a bank on a backend system. It records each bank in the new table
                            SelfServiceBank; its quota counts those rows, so banks made with CanCreateBank no longer
                            count. The migration markSelfServiceBanks records existing banks whose id has the
                            generated shape, and sets unscanned files in those banks to pending.
                            Until clean, content is served only to the owner and holders of the new Role
                            CanUpdateFileScanStatusAtOneBank, which PUT /banks/BANK_ID/files/FILE_ID/scan-status
                            needs; rejected content is not served. Get Files of a Space takes scan_status=pending.
                            File responses gain is_personal, scan_status, scan_status_reason and
                            scan_status_updated_at. New File columns: IsPersonal, ScanStatus, ScanStatusReason,
                            ScanStatusUpdatedAt, ScanStatusUpdatedByUserId.
30/10/2026    TBD           ADDED: v7.0.0 Organisation members. POST/GET /banks/BANK_ID/organisations/
                            ORGANISATION_ID/members and GET/PUT/DELETE .../members/USER_ID link Users to an
                            Organisation with a member_role (owner, admin, member), an optional title, a status
                            (invited, active, suspended, left) and is_primary. New Roles, granted at the space:
                            CanCreateOrganisationMember, CanGetOrganisationMembers, CanUpdateOrganisationMember,
                            CanDeleteOrganisationMember. An active owner or admin member manages members without a
                            Role, any active member reads the list, and a member may accept, leave and change their
                            own title. GET /my/organisations lists the current User's memberships. Each write
                            records both the caller and the person it acted for. New table: OrganisationMember.
30/10/2026    TBD           CHANGED: v7.0.0 Organisations live in a space. The endpoints moved from
                            /obp/v7.0.0/organisations[/ORGANISATION_ID] to
                            /obp/v7.0.0/banks/BANK_ID/organisations[/ORGANISATION_ID], where BANK_ID is a bank or
                            SYS for the system space; responses carry bank_id, and an optional organisation_type
                            can be set. The four Roles now name a space (requiresBankId = true), and
                            CanGetAnyOrganisation is renamed CanGetOrganisation. The migration
                            moveOrganisationsIntoSpaces puts every existing Organisation in SYS and moves the
                            Roles' Entitlements, Entitlement Requests, Consumer Scopes and Groups from the empty
                            bank id to SYS, so existing grants keep exactly the access they had. A Group that also
                            holds non-Organisation Roles stays at the empty bank id and is named in the
                            migration log: grant its Organisation Roles at SYS another way.
29/10/2026    TBD           CHANGED: Super admins (super_admin_user_ids) also hold the virtual Roles
                            CanGetEntitlementRequestsAtAnyBank and CanDeleteEntitlementRequestsAtAnyBank,
                            so on a fresh instance they can see and accept entitlement requests (accepting
                            deletes the request) without first granting themselves those Roles. No new
                            power: a super admin could already grant themselves any Role.
29/10/2026    TBD           FIXED: Endpoints that check their Roles again in the handler
                            (hasAtLeastOneEntitlement, hasAllEntitlements, NewStyle hasEntitlement; e.g. Get
                            Entitlement Requests, v3.0.0 Get User by id / email / username, v3.1.0 Get Consumers)
                            now honour the virtual Roles of super_admin_user_ids and oidc_operator_user_ids,
                            as the ResourceDoc Role check already did, instead of answering 403.
29/10/2026    TBD           ADDED: Files in v7.0.0: documents and photographs stored in a space (a bank, or
                            SYS) and attached to records. POST /banks/BANK_ID/files stores one, base64 in
                            JSON (Role CanCreateFileAtOneBank; is_public true also needs
                            CanCreatePublicFileAtOneBank). GET .../files/FILE_ID, .../content (the bytes,
                            with the file's Content-Type, ETag and Content-Disposition), .../attachments,
                            GET .../files?record_type=&record_id= and GET .../my/files, for the owner, a
                            User given access, or CanGetFileAtOneBank. GET /management/banks/BANK_ID/files
                            lists every file of a space, paginated (CanGetFileAtOneBank). PUT .../files/FILE_ID/is-public
                            (CanCreatePublicFileAtOneBank). POST/DELETE .../attachments and .../access.
                            Public files are served without login by GET .../public-files,
                            .../public-files/FILE_ID and .../public-files/FILE_ID/content, which serve
                            public files only. No AtAnyBank Roles; a Role at SYS covers the system space.
                            Media types are at most image/jpeg, image/png, image/webp, application/pdf
                            (files.allowed_media_types can narrow them); size limit files.max_size_in_bytes
                            (default 10 MB). New column File.IsPublic, new Roles, new tag File, new errors
                            OBP-30586 to OBP-30596, new Glossary item Files.
29/10/2026    TBD           CHANGED: the endpoint auth mode UserOrApplication is replaced by UserXORApplication.
                            A request is either a person acting or an application acting as itself,
                            never a mix. The application acts as itself when there is no User, or the User
                            is its own, the one an OBP-OIDC client-credentials token resolves to (provider
                            obp-oidc#client, named after the client id): then only its Consumer's Scopes
                            count. Otherwise only the User's Entitlements count; a person calling through a
                            Consumer that holds a Scope no longer gets it (DirectLogin needs only the
                            consumer key, so anyone with an account and the key could). Who is let in is
                            now who is recorded as acting. Applies to every endpoint that was
                            UserOrApplication (log cache, telemetry, Platform Apps, Grants, OIDC / Consumer
                            bootstrap, Dynamic Entity definitions, Get My Role, verify credentials, ...).
                            require_scopes_for_all_roles / require_scopes_for_listed_roles no longer make
                            an application acting as itself on an ApplicationOnly or UserXORApplication
                            endpoint also need Entitlements. Dynamic Entity auth_mode accepts the former
                            value UserOrApplication and stores and returns it as UserXORApplication; rows
                            already stored with it read as UserXORApplication. Get My Role's
                            allowed_for_auth_modes names UserXORApplication, and application_only is true
                            only for a User of provider obp-oidc#client.
29/10/2026    TBD           CHANGED: v7.0.0 Attach Open Corridor Promise Evidence, Create Open Corridor
                            Settlement, Create Open Corridor Fee Settlement and Get Open Corridor
                            Settlement are UserXORApplication: a person with the Role at BANK_ID as an
                            Entitlement, or an application acting as itself whose Consumer holds it as a
                            Scope at BANK_ID, such as a bank's Bank Node with a client-credentials token.
                            reported_by_user_id is the application's own User when it acted. A call with no
                            credentials still gets 401, now with ApplicationNotIdentified instead of
                            AuthenticatedUserIsRequired. Response bodies are unchanged.
13/10/2026    TBD           ADDED: Domain APIs have is_publicly_discoverable (new column
                            domain_api.is_publicly_discoverable, false by default). The new public
                            GET /obp/v7.0.0/banks/BANK_ID/domain-apis lists, without authentication, the
                            space's Domain APIs that have it set, with base path, version, title,
                            description, url and openapi_url. POST and PUT .../management/banks/BANK_ID/
                            domain-apis take it as an optional field: false when left out on create,
                            unchanged when left out on update. The management responses include it.
                            ADDED: public GET /obp/v7.0.0/domain-apis lists the publicly discoverable
                            Domain APIs of every space. Public GET /obp/v7.0.0/banks/BANK_ID/domain-apis/
                            resource-docs?base_path=BASE_PATH gives a Domain API's endpoints as OBP
                            Resource Docs, at their full published paths, for API Explorer.
07/10/2026    TBD           CHANGED: GET /management/aggregate-metrics (v3.0.0, v5.1.0 and v6.0.0)
                            covers at most 31 days of metrics per call, set by the new prop
                            aggregate_metrics_max_days (default 31). A range between from_date and
                            to_date longer than that returns 400 with the new error OBP-10069. In
                            v3.0.0 and v5.1.0 a call without from_date used to aggregate the whole
                            metric table; it now covers the 31 days before to_date (or before now).
                            v6.0.0 keeps its own default of the last few minutes. Response bodies are
                            unchanged. The query is also given the endpoint timeout, so the database
                            stops it once the caller has already been answered.
                            FIXED: v3.1.0 top-consumers with anon=true or anon=false returned no rows;
                            it now filters as documented. v5.1.0 and v6.0.0 aggregate-metrics with
                            several include_url_patterns now count a url matching any of them, not
                            only one matching all of them.
04/10/2026    TBD           CHANGED: GET /obp/v5.1.0/system/log-cache/LEVEL (trace, debug, info, warning,
                            error, all) and GET /obp/v7.0.0/management/telemetry accept a Consumer that
                            holds the Role as a Scope, as well as a User who holds it as an Entitlement
                            (authMode UserOrApplication), so a monitoring service can read them as a
                            Platform App with its own application token. A call with no credentials
                            still gets 401, now with ApplicationNotIdentified instead of
                            AuthenticatedUserIsRequired. Response bodies are unchanged.
03/10/2026    TBD           CHANGED: a Dynamic Resource Doc is served under its space, at
                            /obp/dynamic-endpoint/banks/BANK_ID/dynamic-resource-doc/REQUEST_URL, with
                            SYS for the system space. A verb and URL are unique within a space instead of
                            across every space, so the system space and several banks may each have a doc
                            at the same URL. The URL without a space
                            (/obp/dynamic-endpoint/dynamic-resource-doc/REQUEST_URL) still works while
                            only one space has a doc there; when more than one does it returns 409 with
                            the new error OBP-40067, naming the spaces to call it under. API Metrics
                            record the URL with its space, also for a call made without it.
                            CHANGED: a system level Dynamic Resource Doc stores SYS as its bank id
                            instead of NULL, as a Dynamic Entity does. v4.0.0 responses for a system
                            level doc no longer include "bank_id": null.
                            CHANGED index on DynamicResourceDoc: the unique index on
                            (RequestUrl, RequestVerb) is replaced by one on
                            (BankId, RequestUrl, RequestVerb). On every start, before the tables are
                            checked, existing NULL bank ids are set to SYS and the old index is dropped;
                            this does not depend on the migration_scripts props.
30/09/2026    TBD           CHANGED in v7.0.0: a Dynamic Entity record at
                            /obp/v7.0.0/banks/BANK_ID/dynamic-entities/... is followed by a metadata
                            object: created and updated, each with at (UTC), user_id (the User who made
                            the call, an agent's own id when an agent made it) and on_behalf_of_user_id
                            (the User it was made for). List items change shape to
                            {"<entity>": {...}, "metadata": {...}}. Public reads carry the times only.
                            A record held by another connector has no metadata. The unversioned
                            /obp/dynamic-entity/ URLs are unchanged.
                            NEW columns on DynamicData: createdat, updatedat, createdbyuserid,
                            createdbyonbehalfofuserid, updatedbyuserid, updatedbyonbehalfofuserid. They
                            are null for records written before this change; updated* is filled on a
                            record's next save, created* stays null.
29/09/2026    TBD           CHANGED: the "you have been granted a Role" email is queued in the message
                            outbox (outbox_type EMAIL, subject_id = the entitlement_id) in the granting
                            transaction, and sent by the outbox relay. A grant that is rolled back (a
                            request that fails or times out) emails nobody, and SMTP sends no longer run
                            on the shared thread pool, where a burst of grants (e.g. a Group member sync)
                            could stall the API. The relay now always runs (Open Corridor rows are still
                            only relayed when open_corridor_enabled=true); an email not sent is retried
                            with backoff and goes STICKY after 8 attempts, visible and retryable through
                            GET /management/message-outbox?outbox_type=EMAIL. Each email row is claimed
                            before it is sent, so several instances never send it twice, and relay
                            passes no longer overlap. The relay interval prop has a new name:
                            message_outbox.relay_interval_seconds (default 10), replacing
                            open_corridor.outbox_relay_interval, which is no longer read.
29/09/2026    TBD           NEW in v7.0.0: POST /management/groups/GROUP_ID/sync-members[?dry_run=true]
                            brings the Entitlements of a Group's members in line with its current Roles:
                            grants the Roles they lack, deletes those the Group granted but no longer
                            has, and keeps (recorded against that Group) any Role another of the
                            member's Groups still grants. Needs the add-to-group and remove-from-group
                            Roles at the Group's bank.
29/09/2026    TBD           CHANGED: Group memberships are recorded in a new table GroupMembership, so a
                            user added to a Group whose Roles they already held is still its member.
                            POST /users/USER_ID/group-entitlements writes the row; DELETE
                            /users/USER_ID/group-entitlements/GROUP_ID removes it and keeps (re-tagged)
                            any Entitlement another of the user's Groups also grants, instead of
                            deleting it; GET /users/USER_ID/group-entitlements also lists Groups that
                            granted the user nothing; DELETE /management/groups/GROUP_ID removes the
                            Group's rows. Members from before this change are still found through the
                            Entitlements their Groups granted. Responses are unchanged.
29/09/2026    TBD           CHANGED in v7.0.0: POST /users/USER_ID/entitlements returns 404 BankNotFound
                            when bank_id is neither empty, SYS, nor an existing Bank's id (matched
                            exactly, case included). It used to store a grant no Role check would read.
28/09/2026    TBD           NEW in v7.0.0: Platform Apps, the Consumers an installation runs as part of
                            its own deployment (Portal, API Manager, ...). POST, GET
                            /management/platform-apps and DELETE /management/platform-apps/CONSUMER_ID
                            (new Roles CanCreatePlatformApp, CanGetPlatformApps, CanDeletePlatformApp)
                            mark, list and unmark them; the list shows each app's declared Scopes, held
                            or not. PUT /consumers/current/platform-app (no Role, an Application on its
                            own may call it) lets a marked app declare the Scopes it needs and what for.
                            New tables platform_app and platform_app_required_scope. New error codes
                            OBP-35045 to OBP-35048. New Glossary item "Platform Apps".
28/09/2026    TBD           NEW in v7.0.0: POST /consumers/CONSUMER_ID/scopes. As v4.0.0's, but bank_id may
                            be SYS, the system space of Dynamic Entities (v4.0.0 refuses it with
                            BankNotFound), so the Definition Roles can be granted to a Consumer as
                            Scopes through the API. The granting Role (CanCreateScopeAtAnyBank, or
                            CanCreateScopeAtOneBank at bank_id) is checked at the body's bank_id.
28/09/2026    TBD           NEW in v7.0.0: GET /consumers/current/scopes, the Roles the calling Consumer
                            holds as Scopes (role_name, bank_id). No Role; a User or an Application on
                            its own may call it, like GET /consumers/current/identity. For services
                            (Portal, API Manager) to report on their status pages which Scopes they lack.
28/09/2026    TBD           CHANGED: CanCreateConsumer is added to the Roles of an OIDC operator: a
                            virtual Entitlement for users in oidc_operator_user_ids, and granted to the
                            bootstrap user created from oidc_operator_username (only when that user is
                            first created; an existing user keeps its stored Entitlements). OBP-OIDC
                            checks for it at startup when dynamic client registration or client
                            bootstrap is on.
                            CanGetConsumers is also added to the virtual Entitlements of users in
                            oidc_operator_user_ids (the bootstrap user already had it), so that list
                            alone satisfies OBP-OIDC's startup Role check.
28/09/2026    TBD           CHANGED in v7.0.0: GET and PUT /management/banks/BANK_ID/dynamic-entities
                            (list and update Dynamic Entity definitions) accept an Application on its
                            own (auth mode UserOrApplication), as POST already did, so a Consumer
                            holding CanGetDynamicEntityDefinitions / CanUpdateDynamicEntityDefinition
                            as a Scope can call them with a client-credentials token.
28/09/2026    TBD           NEW in v7.0.0: GET /management/system/diagnostics/deployment (Role
                            CanGetConfig), Deployment Checks: whether client addresses are passed on
                            and used, believed only from the proxy, spread across real clients;
                            whether applications pass on their users' addresses; rate-limit set-up;
                            root log level, Telemetry collection, Redis, API Metrics losses. Worked out
                            from props and the last 15 minutes of traffic.
                            NEW prop trust.proxy.peers: addresses or CIDR ranges whose forwarding header
                            is believed. Unset, behaviour is unchanged (believed from anyone).
                            FIXED: an IPv6 client address is now used without the brackets http4s puts
                            round it, in canonical form. IP penalties could not match IPv6 clients.
28/09/2026    TBD           NEW in v7.0.0: GET /management/traffic/top-callers?window=1|5|15, where the
                            traffic on the answering instance is coming from: the busiest Consumers,
                            client IP addresses (every request, authenticated or not), and callers and
                            endpoints, over the last 1, 5 or 15 minutes. Estimated counts from
                            fixed-size tables (the Space-Saving algorithm of Metwally, Agrawal and
                            El Abbadi, 2005), in memory only, 15 minutes kept. New Role
                            CanGetTrafficSources (empty bank id). New error code OBP-10067.
28/09/2026    TBD           NEW cache namespaces message_docs and glossary, shown and invalidated like
                            the others (system/cache in API Manager, POST
                            /management/cache/namespaces/invalidate).
                            message_docs holds the rendered message docs and the connector JSON
                            Schemas, in Redis (moved out of swagger_static) and in each instance's
                            memory; bumping it rebuilds both on every instance within a second.
                            glossary: bumping it reloads the Glossary each instance holds in memory
                            and rebuilds every cached resource-docs document, whose keys carry the
                            Glossary version.
                            The rd_dynamic row now also reports the tag and function list used to
                            check resource-docs filters (size, and when it was last rebuilt).
28/09/2026    e71c90ca0     NEW: IP penalties, an operator's temporary per-minute limit on one IP
                            address, on every endpoint, checked before all other rate limiters.
                            per_minute_limit 0 refuses every request. Always enforced, kept in Redis
                            (shared by every instance), removed automatically on expiry (at most one
                            week). A refused request gets 429 OBP-10062.
                            NEW in v7.0.0: POST, GET /management/ip-penalties and
                            DELETE /management/ip-penalties/IP_ADDRESS, with the new Roles
                            CanCreateIpPenalty, CanGetIpPenalties, CanDeleteIpPenalty (empty bank id).
                            The penalty endpoints are never refused, so a mistake can be undone.
                            NEW error codes: OBP-10062 to OBP-10066.
28/09/2026    TBD           NEW rate-limit scope "documentation" in the self-service (per client IP)
                            limiter, covering every public documentation read under any version prefix:
                            resource-docs, message-docs, api/glossary, api/tags, api/versions,
                            api/error-messages, api/popular-endpoints and the endpoints/*-validations
                            lists. Built-in limits 60 a minute, 1000 an hour, 10000 a day per IP. It
                            stays in shadow mode (X-Rate-Limit-Warning, no 429) even when
                            self_service.rate_limit.mode is enforce, until
                            self_service.rate_limit.documentation.mode = enforce is set.
                            NEW prop: self_service.rate_limit.<scope>.mode, a mode per scope.
                            CHANGED: the resource-docs tags and functions filters are sorted,
                            de-duplicated and limited to values some ResourceDoc carries (static or
                            dynamic, see ResourceDocVocabulary), so every spelling of the same filter,
                            with or without made-up values, shares one cached document. Responses are
                            unchanged: the filters match by membership, and a filter of only unknown
                            values still returns no documents. Cache keys now accept only a
                            ResourceDocFilters, which can only be built this way.
                            NEW Telemetry: resource-docs, Swagger, OpenAPI and message-docs Swagger
                            requests are timed; hits, misses and errors of the Redis-backed document
                            and product caches; outcomes of the self-service limiter per scope.
27/09/2026    TBD           NEW: Telemetry, aggregated numbers about each running instance for
                            Prometheus and Grafana (not API Metrics; see the Glossary entry
                            "Telemetry" and docs/telemetry_conventions.md). Recorded always:
                            requests per endpoint (by operation id, API version and status class),
                            Connector calls per method, Redis commands, cache hits and misses, the
                            database pool, the log dispatch queue, memory, garbage collection and
                            threads.
                            NEW props: telemetry.port.enabled (default false), telemetry.host
                            (default 0.0.0.0), telemetry.port (default 9464). When enabled, a
                            separate port serves Telemetry at /telemetry in the Prometheus text
                            format. It has no authentication: never publish it outside the host or
                            cluster.
                            NEW in v7.0.0: GET /management/telemetry, the same figures as JSON, with
                            the new Role CanGetTelemetry (instance-wide, empty bank id).
                            NEW dependency: Micrometer 1.17.1 (micrometer-core,
                            micrometer-registry-prometheus).
27/09/2026    785f1a4b7     FIXED: three endpoints had lost their Role in the move to http4s and
                            now require it again, so callers without it get 403:
                              GET /obp/v6.0.0/management/connector/traces  CanGetConnectorTrace
                              GET /obp/v6.0.0/management/config-props      CanGetConfigProps
                              PUT /obp/v4.0.0/banks/BANK_ID/atms/ATM_ID    CanUpdateAtm (at BANK_ID)
                            updateAtm had accepted CanCreateAtmAtAnyBank by mistake; it now accepts
                            only CanUpdateAtm at the bank, in line with retiring any-bank Roles.
24/09/2026    TBD           RENAMED and RE-SCOPED: the Roles that gate a Dynamic Entity's
                            DEFINITION, completing the change below. Each System and BankLevel pair
                            is now one Role, granted at a bank's id or at SYS for the system space:

                              CanCreateSystemLevelDynamicEntity, CanCreateBankLevelDynamicEntity
                                -> CanCreateDynamicEntityDefinition
                              CanUpdateSystemLevelDynamicEntity, CanUpdateBankLevelDynamicEntity
                                -> CanUpdateDynamicEntityDefinition
                              CanDeleteSystemLevelDynamicEntity, CanDeleteBankLevelDynamicEntity
                                -> CanDeleteDynamicEntityDefinition
                              CanGetSystemLevelDynamicEntities, CanGetBankLevelDynamicEntities
                                -> CanGetDynamicEntityDefinitions
                              CanBackupSystemDynamicEntity, CanBackupBankLevelDynamicEntity
                                -> CanBackupDynamicEntityDefinition
                              CanDeleteCascadeSystemDynamicEntity
                                -> CanDeleteCascadeDynamicEntityDefinition

                            NEW in v7.0.0: one set of management endpoints for every space,
                            /management/banks/BANK_ID/dynamic-entities (list, create, update, delete,
                            backup, cascade delete), where BANK_ID is a bank's id or SYS. The Role is
                            checked at that BANK_ID, and every response carries bank_id, SYS included.
                            SYS is accepted as BANK_ID only by endpoints that declare it; everywhere
                            else it is still an unknown bank (404).

                            NEW in v7.0.0: the records themselves, at
                            /obp/v7.0.0/banks/BANK_ID/dynamic-entities/ENTITY_NAME[/RECORD_ID], and the
                            my/, public/, community/ and .../access forms after dynamic-entities/.
                            Same checks and storage as /obp/dynamic-entity/, but every response carries
                            bank_id, SYS included. The unversioned URLs are unchanged.

                            The older /management/system-dynamic-entities endpoints (v4.0.0, v6.0.0)
                            keep working and check the same Roles at SYS.

                            NOTHING TO DO for an ordinary upgrade: a second migration renames the
                            stored Roles across Entitlements, Entitlement Requests, Consumer Scopes and
                            Group Role lists, moving system level ones to SYS. A system level Group the
                            first migration left behind because it also held a Definition Role now
                            moves to SYS, unless it holds a Role from outside Dynamic Entities. An
                            instance that runs with migration scripts disabled must re-grant by hand.

                            FIXED, found while doing this:
                            - DELETE /management/diagnostics/dynamic-entities/orphaned-records treated
                              every system level record as orphaned, because records store SYS while
                              definitions call the system space None, and so deleted them all. It now
                              compares the two in the same form.
                            - GET /obp/v6.0.0/management/system-dynamic-entities reported a
                              record_count of 0 for every entity: it counted records with a NULL bank id.
                            - Backing up a system level entity (v6.0.0) always returned 403, because it
                              checked the entity's Get Record Role at the empty bank id, and it granted
                              that Role on the backup there too, where nothing reads it. Both use SYS.
                            - Updating a Dynamic Entity definition (v6.0.0) whose id does not exist in
                              that space answered 400 InvalidJsonFormat; it now answers 404
                              DynamicEntityNotFoundByDynamicEntityId.

24/09/2026    TBD           RENAMED and RE-SCOPED: the Roles that gate a Dynamic Entity's records.
                            A Role that was called CanCreateDynamicEntity_SystemCountry or
                            CanCreateDynamicEntity_Country is now CanCreateDynamicEntityRecord_Country
                            in both cases, and the same for Get, Update and Delete, for
                            CanGrantDynamicEntityRowAccess_, and for the auto-generated field Roles
                            CanWriteDynamicEntityField_ and CanGetDynamicEntityField_.

                            The name no longer says which space the Role applies to; the Entitlement's
                            bank id does. A Role for a bank's entity is granted at that bank as before.
                            A Role for a system level entity is now granted at the bank id SYS rather
                            than at the empty bank id, because a Role that names its space cannot be
                            granted at no space at all.

                            Two Roles are gone and cannot be migrated:
                            CanCreateAnyBankLevelDynamicEntity and CanGetAnyBankLevelDynamicEntities.
                            One Entitlement row for either authorised every bank on the instance,
                            including banks onboarded later, which is what this work removes. Their
                            holders are named in the migration log; grant the per bank Role instead, at
                            each bank where it is needed.

                            NOTHING TO DO for an ordinary upgrade: a migration rewrites the stored
                            names and moves the system level ones to SYS, across Entitlements,
                            Entitlement Requests, Consumer Scopes and the Role list on a Group. A Group
                            holding only these Roles moves to SYS with them; one that also holds other
                            Roles stays where it is and is named in the migration log, because its
                            Dynamic Entity Roles then need granting another way.

                            An instance that runs with migration scripts disabled must re-grant by
                            hand; the log entry names what would have moved.

                            The Roles that gate a Dynamic Entity's DEFINITION -- creating, editing and
                            deleting the entity itself -- are NOT part of this change. They keep their
                            names and their empty bank id for now, because the system level management
                            endpoints carry no space in their URL for the framework to read. They
                            change in the release that gives those endpoints a space.

```
Date          Commit        Action
26/12/2026    TBD           ADDED: v6.0.0 GET /regulated-entities/REGULATED_ENTITY_ID/jwks, for CLIENTS. It returns the
                            current public keys of a Regulated Entity as a JSON Web Key Set (JWKS), built from the
                            certificates the entity holds. Anyone can call it, without logging in. Each key carries
                            its certificate in x5c, and its kid and x5t#S256 are the SHA-256 thumbprint of the
                            certificate. During a renewal the key set holds the old and the new key. An entity with
                            no current certificate gives an empty key set, and an unknown entity gives HTTP 404 with
                            OBP-34100. No new Role and no new props.
23/09/2026    TBD           CHANGED, action required: seven Roles are now granted per bank
                            rather than instance wide. They are the five Counterparty Attribute
                            Roles (CanCreateCounterpartyAttribute, CanGetCounterpartyAttribute,
                            CanGetCounterpartyAttributes, CanUpdateCounterpartyAttribute,
                            CanDeleteCounterpartyAttribute), CanGetAdapterInfoAtOneBank and
                            CanConfigureAmqpBankBroker.

                            All seven were declared requiresBankId = false. That flag does more
                            than widen what a Role is called: it tells OBP to look the
                            Entitlement up at the empty bank id, ignoring whichever bank the
                            request was about, so one row let its holder act at every bank on
                            the instance, including banks onboarded later. Each of these Roles
                            acts on something belonging to a single bank -- a Counterparty
                            Attribute hangs off one bank's account, adapter information is asked
                            for one bank, and an AMQP broker registration is where one bank's
                            settlement and credit messages are published -- and every comparable
                            Role in OBP already names a bank.

                            ACTION FOR OPERATORS: existing Entitlements are NOT migrated. A row
                            held at the system scope (bank_id empty) stops authorising these
                            endpoints on upgrade. Grant the Role again at each bank where the
                            holder needs it:

                              POST /obp/v7.0.0/users/USER_ID/entitlements
                              { "bank_id": "BANK_ID", "role_name": "CanConfigureAmqpBankBroker" }

                            Find who is affected before upgrading with
                            GET /obp/v6.0.0/entitlements (or the roles-with-counts endpoint) and
                            look for these Role names with an empty bank_id. There is no
                            automatic expansion on purpose: the old grant covered every bank, and
                            reproducing that would write one row per bank per holder for
                            permissions an operator may only have wanted at one or two of them.

                            The stale system scoped rows authorise nothing after the upgrade and
                            can be deleted once the per bank grants are in place.

                            This is the first instalment of a longer direction: Roles that let a
                            holder act on ANY bank are being retired in favour of Roles that name
                            one bank. System Roles, whose subject is the instance rather than a
                            bank, are not affected.

```
Date          Commit        Action
26/12/2026    TBD           ADDED: v6.0.0 GET /regulated-entities/REGULATED_ENTITY_ID/jwks, for CLIENTS. It returns the
                            current public keys of a Regulated Entity as a JSON Web Key Set (JWKS), built from the
                            certificates the entity holds. Anyone can call it, without logging in. Each key carries
                            its certificate in x5c, and its kid and x5t#S256 are the SHA-256 thumbprint of the
                            certificate. During a renewal the key set holds the old and the new key. An entity with
                            no current certificate gives an empty key set, and an unknown entity gives HTTP 404 with
                            OBP-34100. No new Role and no new props.
23/09/2026    TBD           RENAMED props: dynamic_code_compile_validate_enable is now
                            dynamic_code_obp_calls_are_restricted, and
                            dynamic_code_compile_validate_dependencies is now
                            dynamic_code_allowed_obp_methods.

                            The old names read as "validate that the dynamic code compiles",
                            which is not what they do -- the code is compiled either way. What
                            they control is an allowlist of the OBP methods dynamic code may
                            call: with the gate on, creating or updating a body that calls an
                            OBP method outside the list is rejected with OBP-40047 naming the
                            method. It is an allowlist on OBP's own API surface, NOT a sandbox:
                            it does not restrict file, network or reflection access, and does
                            not check general scala/java library calls.

                            Both old names are still read, so an instance that set either keeps
                            its behaviour; using one logs a deprecation warning naming the new
                            name. Set the new name and the old one is ignored. Nothing changes
                            for an instance that set neither -- the gate still defaults to false,
                            meaning dynamic code may call any OBP method, and only matters once
                            allow_user_generated_scala_code is true.

                            No behaviour change, names only.

Date          Commit        Action
26/12/2026    TBD           ADDED: v6.0.0 GET /regulated-entities/REGULATED_ENTITY_ID/jwks, for CLIENTS. It returns the
                            current public keys of a Regulated Entity as a JSON Web Key Set (JWKS), built from the
                            certificates the entity holds. Anyone can call it, without logging in. Each key carries
                            its certificate in x5c, and its kid and x5t#S256 are the SHA-256 thumbprint of the
                            certificate. During a renewal the key set holds the old and the new key. An entity with
                            no current certificate gives an empty key set, and an unknown entity gives HTTP 404 with
                            OBP-34100. No new Role and no new props.
23/09/2026    TBD           REMOVED: the dynamic-code sandbox, and with it the props
                            dynamic_code_sandbox_enable and dynamic_code_sandbox_permissions.
                            An instance that still sets either will simply ignore them.

                            It wrapped runtime-compiled dynamic endpoint / connector code in
                            AccessController.doPrivileged with a restricted permission set, to
                            limit file, network and reflection access. SecurityManager was
                            removed in JDK 24 (JEP 411, completed by JEP 486) and OBP now
                            requires JVM 25, so doPrivileged is a pass-through on every runtime
                            that can run this code: the sandbox could not restrict anything,
                            while still costing a privileged wrapper on each dynamic call and
                            an ExecutionContext wrapper on every task. It is deleted rather
                            than left as a switch implying isolation it cannot deliver.

                            Behaviour is unchanged, because the sandbox already enforced nothing
                            on a supported JVM. What changes is that this is now explicit:
                            dynamic code runs with the full privileges of the OBP process. The
                            controls that DO work are allow_user_generated_scala_code (the
                            master gate, still false by default),
                            dynamic_code_obp_calls_are_restricted (the allowlist of
                            callable OBP methods) and dynamic_code_requires_approval
                            (maker-checker). Anyone who believed the sandbox was containing
                            untrusted dynamic code should re-read those three.

                            The early-return recovery that lived in the same wrapper is kept as
                            DynamicUtil.DynamicCodeBody.force, so `return errorResponse(...)` in
                            a dynamic body still yields its response rather than a 500.
                            CompiledObjects.sandboxEndpoint(bankId) becomes compiledEndpoint()
                            and DynamicCompileEndpoint.boundBankId is gone; both existed only to
                            select the per-bank permission set. Five Sandbox scenarios in
                            DynamicUtilTest are removed - three of them had been silently
                            cancelling on every run since the build moved to JDK 21+.

Date          Commit        Action
26/12/2026    TBD           ADDED: v6.0.0 GET /regulated-entities/REGULATED_ENTITY_ID/jwks, for CLIENTS. It returns the
                            current public keys of a Regulated Entity as a JSON Web Key Set (JWKS), built from the
                            certificates the entity holds. Anyone can call it, without logging in. Each key carries
                            its certificate in x5c, and its kid and x5t#S256 are the SHA-256 thumbprint of the
                            certificate. During a renewal the key set holds the old and the new key. An entity with
                            no current certificate gives an empty key set, and an unknown entity gives HTTP 404 with
                            OBP-34100. No new Role and no new props.
22/09/2026    TBD           CONFIG CHANGE: public_obp_mcp_url now denotes the MCP instance that
                            external clients can authenticate against (AUTH_PROVIDER=obp-oidc,
                            OBP_AUTHORIZATION_VIA=oauth, full OAuth 2.1 + Dynamic Client
                            Registration), rather than simply "the MCP server". Its built-in
                            default moves from http://localhost:9100 to http://localhost:9101.

                            A second prop, public_obp_mcp_internal_url, names the internal
                            instance that Opey uses (AUTH_PROVIDER=bearer-only,
                            OBP_AUTHORIZATION_VIA=consent), default http://localhost:9100.

                            DevOps action: in each environment, check what
                            OBP_PUBLIC_OBP_MCP_URL is set to. If it points at the internal /
                            Opey instance, move that value to OBP_PUBLIC_OBP_MCP_INTERNAL_URL
                            and set OBP_PUBLIC_OBP_MCP_URL to the external OAuth instance. If it
                            already points at the external instance, leave it and add the
                            internal one. If either variable is unset, note that the built-in
                            default for public_obp_mcp_url has moved port.

                            Why it matters: these props feed the public App Directory (GET /apps,
                            authentication not required), which external clients and agents use
                            for discovery. If public_obp_mcp_url names the internal instance, a
                            client connects and can list tools but every call then fails with
                            consent_required - a failure that presents as a healthy server.

                            Verify with: curl -H 'Accept: application/json' <api>/apps and confirm
                            both MCP entries appear with the expected URLs. Each instance reports
                            its own live mode at <url>/status (field: Outbound to OBP-API
                            (OBP_AUTHORIZATION_VIA)); that is the source of truth, while the props
                            only say where the instances are.
03/09/2026    (pending)     RETIRED PROP: mapper_rules.create_foreign_keys. It configured Lift
                            Schemifier's foreign-key creation, and Schemifier is no longer called
                            anywhere in obp-api - the whole net.liftweb.mapper surface was removed
                            once the last Mapper entity moved to Doobie; the schema comes from
                            Liquibase, which has no equivalent setting because foreign keys are
                            declared in the changelog itself. Setting this prop now has no effect.

15/08/2026    614e7294e     BUILD/DEPLOY CHANGE: obp-api and obp-commons are built with Scala 2.13.
                            The class files this produces are Java 25, where 2.12 emitted Java 8
                            whatever -release said - 2.13 honours -release fully. Anything loading
                            these artifacts on a JVM below 25 now fails at class load with
                            UnsupportedClassVersionError rather than at first call. The Docker
                            images and CI already run 25; an operator running the jars on their own
                            JVM has to be on 25 as well.

                            Two dependency swaps are visible to anyone assembling their own
                            artifact: cglib is replaced by byte-buddy, which generates the Connector
                            proxies (cglib bundles ASM 7.1 and cannot read class files this new),
                            and scalacache moves 0.9.3 to 0.28.0, which changes how a failed Redis
                            decode is reported - it returns a value rather than throwing, and is
                            still treated as a cache miss.

                            No API signature changed. Endpoint behaviour, request and response
                            shapes and error codes are the same; per-version test counts match the
                            2.12 baseline.

                            The DOCUMENTATION of response shapes is corrected in 62 typed response
                            bodies (resource-docs/swagger). 2.12 described a bare-List response by
                            reflecting over the cons cell - publishing its head/tl internals - and
                            described nested collection fields as empty objects. Both now read
                            {"type":"array", ...} with the element's real schema under items. The
                            responses themselves are unchanged; only their published description
                            moved, from wrong to right. Verified against a 2.12 baseline diff:
                            0 breaking changes, 62 corrections, 0 regressions.

13/08/2026    298e1af87     Added props open_corridor.platform_bank_id.
                            The platform fee accrual endpoints settle to the platform, which is
                            modelled as a bank; this names its BANK_ID. There is no usable default,
                            so sweeping accrued platform fees fails with OBP-10035 until it is set
                            rather than paying an unintended bank. Only relevant on an instance that
                            has Open Corridor turned on and settles platform fees; instances that do
                            not need no action.

13/08/2026    7bfefcb9f     BEHAVIOUR CHANGE: a consent is now resolved against the Consumer that
                            created it, which makes sca_front_end_consumer_ids REQUIRED for anyone
                            running Redirect SCA or their own approval screen.
                            Berlin Group scopes a dynamically created resource to "the same TPP"
                            that created it (Implementation Guidelines 4.11) and UK scopes GET and
                            DELETE of an account-access-consent to one "that they have created".
                            Previously a PSU match ended the enquiry before the Consumer was ever
                            compared, so a second TPP holding a session for the same PSU could read
                            and revoke a consent the first TPP had created. That short circuit is
                            gone.

                            Who is affected: any instance whose Strong Customer Authentication
                            screen is served by a different Consumer than the TPP that creates the
                            consent — which is every Berlin Group Redirect deployment, because under
                            Redirect the PSU authenticates at the ASPSP and the authorisation calls
                            therefore arrive from the ASPSP's own front end. Nothing in the request
                            distinguishes that front end from a second TPP holding a PSU session, so
                            the ASPSP has to declare it.

                            Symptom if you do not:
                            POST /berlin-group/v1.3/consents/{consentId}/authorisations returns
                            403 OBP-35015 (ConsentDoesNotMatchConsumer). SCA cannot start and the
                            consent stays at "received". The UK approval screen's read of an
                            unclaimed consent is governed by the same declaration.

                            Action: set sca_front_end_consumer_ids to the consumer_id (not the
                            consumer key) of whatever serves the approval screen — the OBP Portal in
                            a stock deployment, found with
                              select consumerid, name, redirecturl from consumer
                                where redirecturl like '%<sca-frontend-host>%';
                            Comma separate several. The older
                            berlin_group_sca_front_end_consumer_ids is still read, so an instance
                            already configured for Berlin Group Redirect SCA needs no edit. Empty
                            stays the default, and empty keeps the creating-TPP rule applying to
                            every caller.

                            Note APIUtil.scaFrontEndConsumerIds is a val read at class
                            initialisation and props are packaged inside obp-api.jar, so the change
                            needs a rebuild before restarting — a plain restart keeps the old value.

                            Also added props consent_allow_legacy_unrecorded_tpp (default false).
                            A consent recording no creating Consumer now matches no caller and is
                            refused; rows like that predate the Consumer being recorded at all.
                            Turning this on restores the old behaviour for them, and the old
                            behaviour is that ANY authenticated caller can read and revoke them,
                            which is why it warns on every use. It is a migration window, not a
                            setting: create again the affected consents and turn it back off.

12/08/2026    5f1f90694     Added props uk_open_banking_expired_consents_interval_in_seconds
                            (default 601) and system_views.reconcile_permissions_at_boot.
                            The consent expiry sweep is the UK counterpart of the existing
                            berlin_group_ and obp_ keys, but unlike those it runs by default; set it
                            to 0 to stop it. Turning it off does not grant access to an expired
                            consent — checkUKConsent rejects one reactively on every request — the
                            sweep only keeps the stored status accurate for GET and dashboard
                            purposes.

                            system_views.reconcile_permissions_at_boot defaults to TRUE, and that
                            default rewrites data: at every boot the UK Open Banking and Berlin
                            Group system views are reconciled to the permission set this build
                            defines. It is deliberate — a permission set the code tightened has to
                            reach the installations that have the problem, not only fresh ones — but
                            an operator who has hand-tuned those rows will see the edits overwritten
                            and should set it to false, which logs a warning and falls back to
                            create-if-absent.

28/07/2026    bc2b2aeb3     BEHAVIOUR CHANGE: UK Open Banking PSD2 gate now reads the mTLS
                            transport certificate (PSD2-CERT), not TPP-Signature-Certificate.
                            When requirePsd2Certificates=ONLINE, the certificate identifying the
                            TPP is now taken per API standard (APIUtil.tppCertificateForStandard):
                            - Berlin Group URLs (/berlin-group/): TPP-Signature-Certificate
                              (the QSEAL signing certificate) — unchanged.
                            - UK Open Banking (/open-banking/) and OBP-native (/obp/) URLs:
                              PSD2-CERT (the mTLS transport certificate / QWAC, set by the
                              reverse proxy that terminates mTLS, or by in-process mTLS
                              termination via mtls.enabled=true).
                            Previously ALL standards read TPP-Signature-Certificate, which the
                            UK Open Banking specification never mentions.

                            Who is affected: instances running requirePsd2Certificates=ONLINE
                            whose UK Open Banking TPPs currently pass the gate by sending
                            TPP-Signature-Certificate. After upgrading, those requests fail with
                            OBP-20306 (X509CannotGetCertificate) until the TPP's transport
                            certificate reaches OBP as PSD2-CERT. Before upgrading such an
                            instance, confirm the mTLS/proxy hop forwards the client certificate
                            (see docs/MTLS.md, "Which certificate identifies the TPP") and that
                            the regulated-entity records match the QWAC's issuer CN + serial
                            number (a QWAC and a QSEAL usually differ in both). Instances with
                            requirePsd2Certificates=NONE or CERTIFICATE are unaffected, as are
                            Berlin Group consumers.
05/06/2026    TBD           FEATURE: Dynamic Entity field-level write/read role permissions
                            (per-property writeRole/readRole + PATCH write path; read-restricted
                            fields omitted from GET). See Glossary "Dynamic-Entities".
26/05/2026    TBD           BEHAVIOUR RESTORE: api_disabled_versions / api_enabled_versions
                            once again retire only the URL prefix, not the underlying endpoints
                            on newer prefixes — restoring the pre-http4s-migration cascade
                            contract. Specifically: if v2.0.0 is in api_disabled_versions, then
                            /obp/v2.0.0/foo returns 404 (handled at startup by Http4sApp.gate),
                            but the same endpoint reached via /obp/v4.0.0/foo (any enabled
                            newer version) continues to serve through the path-rewriting
                            cascade. A regression in early May 2026 had inverted this by
                            adding a per-request implementedInApiVersion check inside
                            ResourceDocMiddleware; that check is now removed.

                            Who is affected: installations that set api_disabled_versions /
                            api_enabled_versions AND relied on the May-2026 strict behaviour
                            to remove an older version's endpoints from newer prefixes. To
                            retain that strict behaviour, switch to api_disabled_endpoints
                            (operationId list) — that Prop is still enforced per request by
                            the middleware and kills the endpoint on every prefix it would
                            otherwise be reachable from.

                            The contract is enforced in ResourceDocMiddleware.scala / Http4sApp.gate;
                            ResourceDocMiddlewareEnableDisableTest pins it. (Formerly documented in
                            LIFT_HTTP4S_MIGRATION.md, retired after the Lift → http4s migration completed.)
05/03/2026    TBD           BREAKING CHANGE: Removed allow_entitlements_or_scopes config flag.
                            This global flag allowed consumer scopes as an alternative to user
                            entitlements for ALL endpoints. It has been replaced by per-endpoint
                            EndpointAuthMode on ResourceDoc with four modes:
                            - UserOnly (default) — user entitlement required
                            - ApplicationOnly — consumer scope required, no user needed
                            - UserOrApplication — consumer scope OR user entitlement
                            - UserAndApplication — consumer scope AND user entitlement
                            Migration: add authMode = UserOrApplication to individual ResourceDoc
                            instances that previously relied on allow_entitlements_or_scopes=true.
                            The verifyUserCredentials endpoint is the first to use UserOrApplication.
                            require_scopes_for_all_roles and require_scopes_for_listed_roles are
                            unaffected and continue to work.
27/02/2026    24035862      Http4s server bind address configuration
                            Added bind_address property for http4s server configuration:
                            - bind_address: Optional property to specify the network binding address
                            - Falls back to parsing hostname property if not set
                            - Maintains backward compatibility with existing hostname configuration
11/12/2025    3c2df942      BREAKING CHANGE: Migration from Akka to Apache Pekko™ 1.1.2
                            Replaced Akka 2.5.32 with Apache Pekko™ 1.1.2 to address Akka licensing changes.
                            Updated all imports from com.typesafe.akka to org.apache.pekko.
                            Updated Jetty from 9.4.50 to 9.4.58 for improved Java 17 compatibility.

                            Migrated all actor systems to Apache Pekko™ and fixed critical scheduler
                            actor system initialization conflicts.
                            Consolidated all schedulers to use shared ObpActorSystem.localActorSystem.
                            Prevented multiple actor system creation during application boot.

                            Fixed actor system references in all schedulers:
                            - DataBaseCleanerScheduler
                            - DatabaseDriverScheduler
                            - MetricsArchiveScheduler
                            - SchedulerUtil
                            - TransactionRequestStatusScheduler

                            Resolved 'Address already in use' port binding errors.
                            Eliminated ExceptionInInitializerError during startup.
                            Fixed race conditions in actor system initialization.
                            All scheduler functionality preserved with improved stability.
TBD           TBD           Performance Improvement: Added caching to getProviders endpoint
                            Added configurable caching with memoization to GET /obp/v6.0.0/providers endpoint.
                            - Default cache TTL: 3600 seconds (1 hour)
                            - Configurable via props: getDistinctProviders.cache.ttl.seconds
                            - Significantly reduces database load for provider list lookups
TBD           TBD           Changes to non stable endpoints: DevOps endpoint path updates
                            Changed /dev-ops/ to /devops/ for all DevOps operational endpoints:
                            - v5.1.0: /dev-ops/log-cache/LOG_LEVEL -> /devops/log-cache/LOG_LEVEL
                            - v6.0.0: /dev-ops/migrations -> /devops/migrations
                            This affects all clients calling these endpoints. Please update your API calls accordingly.
18/11/2025    TBD           Breaking Role Name changes.
                            CanGetCustomer -> CanGetCustomersAtOneBank (singular and plural now use same role)
                            CanGetCustomersMinimal -> CanGetCustomersMinimalAtOneBank
                            CanGetCustomersMinimalAtAnyBank -> CanGetCustomersMinimalAtAllBanks
18/11/2025    0dec2832      Breaking Role Name changes. 
                            CanGetCustomersAtAnyBank -> CanGetCustomersAtAllBanks 
                            and 
                            CanGetCustomers -> CanGetCustomersAtOneBank
26/09/2025    77d54c2e      Added Ethereum Connector Configuration
                            Added props ethereum.rpc.url, default is http://127.0.0.1:8545
04/08/2025    d282d266      Enhanced Email Configuration with CommonsEmailWrapper
                            Replaced Lift Mailer with Apache Commons Email for improved email functionality.
                            Added comprehensive SMTP configuration options:
                            - mail.smtp.auth (authentication support)
                            - mail.smtp.user (SMTP username)
                            - mail.smtp.password (SMTP password)
                            - mail.smtp.starttls.enable (STARTTLS support)
                            - mail.smtp.ssl.enable (SSL support)
                            - mail.smtp.ssl.protocols (TLS protocol selection)
                            - mail.smtp.ssl.trust (certificate trust options)
                            - mail.debug (SMTP debugging)
                            - mail.users.userinfo.sender.address (default sender)
                            Added configuration examples forTesobe mail servers.
                            All email functionality (password reset, validation, notifications) now uses CommonsEmailWrapper.
25/06/2025    e49ebb4f      Added props BG_remove_sign_of_amounts, default is false.
                            If set to true, the sign of amounts will be removed in the BGv1.3 getTransaction endpoints. 
17/03/2025    166e4f2a      Removed Kafka commits: 166e4f2a,7f24802e,6f0a3b53,f22763c3,
                            76fd73f7,7d1db2c2,dde267b1,7f259e49,00885604,a2847ce2,89ee59ac
17/02/2025    5877d2f2      Bootstrap Super User
                            Added props super_admin_username=TomWilliams
                            Added props super_admin_inital_password=681aeeb9f681aeeb9f681aeeb9 
                            Added props super_admin_email=tom@tesobe.com
24/01/2025    ad68f054      Added props skip_consent_sca_for_consumer_id_pairs .
03/02/2024    7bcb6bc5      Added props oauth2.keycloak.source_of_truth, default is false.
                            oauth2.keycloak.source_of_truth = true turns sync ON.
                            It is used to sync IAM of OBP-API and IAM of Keycloak.
                            In case that access token issued by Keycloak contains roles assiggned to a consumer, for instance:
                            "open-bank-project": {
                              "roles": [
                                "CanGetConsentsAtAnyBank",
                                "uma_protection"
                              ]
                            }
                            OBP-API add the role CanGetConsentsAtAnyBank to the consumer "open-bank-project" via Scopes feature.
                            The role "uma_protection" is ignored because there is no such a role at OBP-API side.
12/11/2024    d2e711b4      Added props rabbitmq_connector.virtual_host, default is /.
                            If you need to set it, please make sure you already add the virtual_host to the rabbitmq and grant the access to the user:
                            eg: run `rabbitmqctl add_vhost /obp/` => create the `/obp/` 
                            and run `rabbitmqctl set_permissions -p /obp/ obp ".*" ".*" ".*"` => grant user `obp` the access permissions.
12/11/2024    d2e711b4      Added props rabbitmq.adapter.enabled, default is false
12/11/2024    a5253b4e      Added props rabbitmq.use.ssl, default is false
30/10/2024    e69161b6      set V121, V130 and V200 status to DEPRECATED
29/10/2024    c83032f0      added the props for RabbitMq connector:
                            Added props rabbitmq_connector.host=localhost
                            Added props rabbitmq_connector.port=5672
                            Added props rabbitmq_connector.username=obp
                            Added props rabbitmq_connector.password=obp                                                       
24/10/2024    dce8cd0b      removed both v140 and v200 payments endpoints: createTransactionRequest, getTransactionRequests and answerTransactionRequestChallenge
11/09/2024    c7398e2e      Unfreeze and freeze the connector meta to pass the tests, because 5 new fields were added to the transactionRequest class: 
                            payment_start_date, payment_end_date, payment_execution_Rule, payment_frequency, and payment_day_of_execution.
12/01/2024    e14946b8      Renamed table MappedExpectedChallengeAnswer => ExpectedChallengeAnswer and removed prefix 'm' from fields. 
16/11/2023    2b8811dc      Added show_used_connector_methods, default is false. 
30/10/2023    4e82c66c      Added createLocalisedResourceDocJson.cache.ttl.seconds, default is 3600 
13/10/2023    d87c99d8      Added props hikari.connectionTimeout, default is from hikari. 
                            Added props hikari.maximumPoolSize, default is from hikari. 
                            Added props hikari.idleTimeout, default is from hikari. 
                            Added props hikari.keepaliveTime, default is from hikari. 
                            Added props hikari.maxLifetime, default is from hikari. 
24/08/2023    bcb8fcfd      Added props expectedOpenFuturesPerService, default is 100. 
16/08/2023    4d8dfa66      Added props short_endpoint_timeout, default is 1. 
                            Added props medium_endpoint_timeout, default is 7. 
                            Added props long_endpoint_timeout, default is 60. 
03/05/2023    bcb8fcfd      Added props transactionRequests_payment_limit, default is 100000. 
20/01/2023    c26226e6      Added props show_ip_address_change_warning, default is false. 
29/09/2022    eaa32f41      Added props excluded.response.behaviour, default is false. Set it to true to activate the props: excluded.response.field.values. Note: excluded.response.field.values can also be activated on a per call basis by the url param ?exclude-optional-fields=true
07/09/2022    53564924      renamed props `language_tag` to `default_locale`, default is en_GB.
08/08/2022    1ff7bf0a      removed props `meeting.tokbox_enabled`, `meeting.tokbox_api_key` and `meeting.tokbox_api_secret`. 
                            removed three endpoints: getMeetings, getMeeting and createMeeting in V200.
05/08/2022    ba690c1f      renamed props `transaction_request_challenge_ttl` to `transactionRequest.challenge.ttl.seconds`. 
02/08/2022    7b06563f      added new props `userAuthContextUpdateRequest.challenge.ttl.seconds`, default is 600 seconds. 
01/08/2022    d94687d6      added new props `answer_transactionRequest_challenge_allowed_attempts`, default is 3 .  
03/05/2022    5fe70270      added new props `transaction_request_challenge_ttl`, default is 600 seconds.  
31/03/2022    a0262c3f      added new value SIMPLE to props `transactionRequests_supported_types`  
                            added new props `SIMPLE_OTP_INSTRUCTION_TRANSPORT`, default value is `DUMMY`
24/02/2022    2882805c      removed `kafka`,`kafka_vJune2017` and `kafka_vMar2017` connectors
24/02/2022    c7a206fc      removed `obpjvm` relevent connectors and java adapter `obp-ri-xxx` dependences
18/01/2022    150a4d53      Added the security manager relevant props,they only used for the dynamic code endpoints
                            dynamic_code_sandbox_enable, default is false 
                            dynamic_code_sandbox_permissions, default is a list, please check sample.props.template
                            dynamic_code_compile_validate_enable, default is false
                            dynamic_code_compile_validate_dependencies, default is a list, please check sample.props.template
01/11/2021    03305d2b      Added props: rest_connector_sends_x-sign_header, default is false
17/09/2021    e65cd51d      Added props: webui_main_faq_external_link, default is obp static file: /main-faq.html
09/09/2021    65952225      Added props: webui_support_email, default is contact@openbankproject.com
02/09/2021    a826d908      Renamed Web UI props:  
                            webui_post_user_invitation_privacy_conditions_value => webui_privacy_policy
                            webui_post_user_invitation_terms_and_conditions_value => webui_terms_and_conditions
20/08/2021    2ad1a3b0      Updated implementations of Akka, Rest and Stored Procedure connectors via the builder.  
18/08/2021    83c3b4fa      Added props: webui_favicon_link_url, default is /favicon.ico
18/08/2021    5924c820      Added props: webui_api_documentation_bottom_url, default is https://github.com/OpenBankProject/OBP-API/wiki
                            Added props: webui_privacy_policy_url, default is https://openbankproject.com/privacy-policy
30/06/2021    cf2dd987      Changed props, static will cache 24 hours, dynamic only 1 hour as default.
                            dynamicResourceDocsObp.cache.ttl.seconds=3600
                            staticResourceDocsObp.cache.ttl.seconds=3600
30/06/2021    cf2dd987      Added props: email_domain_to_entitlement_mappings, default is empty
                            We can automatically grant the Entitlements required to the User has access to via their validated email domain. 
                            Entitlements are generated /refreshed both following manual locin and Direct Login token generation (POST).
29/06/2021    98c5503c      Existing Props authUser.skipEmailValidation now defaults to false (i.e. we now force email validation by default)
29/06/2021    0b08199b      Added props: email_domain_to_space_mappings, default is empty
                            We can automatically grant the Entitlements required to use all the Dynamic Endpoint roles belonging to 
                            the bank_ids (Spaces) the User has access to via their validated email domain. Entitlements are 
                            generated /refreshed both following manual locin and Direct Login token generation (POST).
26/06/2021    62fe53d9      Added props: consumer_registration.display_app_type, default is 'true'.
                            Support removing the app type checkbox during consumer registration
24/06/2021    e863c9dd      Added props: brands_enabled, default is 'false'.
                            Support multiple brands on one instance. Note this needs checking on a clustered environment
14/03/2021    e29001e2      Added props: webui_login_page_instruction_title, default is 'Log on to the Open Bank Project API'.
                            The clients can customise the login page instraction title.
13/03/2021    3c9880a9      Added props: featured_api_collection_ids, default is Empty.
                            This props is used for the featured api collections. Eg: API_Explorer will consume it to modify the Home Page.
11/03/2021    ae211dd9      Added props: default_auth_context_update_request_key, default is CUSTOMER_NUMBER.
                            This props is used for the User Onboard page, we can have the default identifier key.
                            The different banks may have different identifiers for their customers, eg: CUSTOMER_NUMBER, TAX_ID...
20/09/2020    609d4e77      Added props: entitlement_list_1 and new_user_entitlement_list . default is empty.
                            we can grant the default roles to the new validated user, eg:
                            entitlement_list_1=[CanGetConfig, CanUseAccountFirehoseAtAnyBank]
                            new_user_entitlement_list=entitlement_list_1
10/09/2020    95cd5329      Added props: glossary_requires_role. default is false. If set it as `true`, then OBP will 
                            check the authentication and CanReadGlossary Role for the endpoint: `Get API Glossary`.
12/08/2020    51621aa1      Added props: webui_legal_notice_html_text. If we set the props, the content will be showed as the legal notice on the registration page 
11/08/2020    5319a5f8      WARNING: Added new account routing system. 
                            - Impacted endpoints: Create Account, Create Account (POST) and Update Account.
                              multiple account routings can now be put in the "account_routings" field.
                            - Impacted connector messages: OutBoundUpdateBankAccount, OutBoundCreateBankAccount,
                              OutBoundCreateBankAccountLegacy, OutBoundAddBankAccount and OutBoundCreateSandboxBankAccount.
                              Parameters "accountRoutingScheme" and "accountRoutingAddress" have been replaced by a List[AccountRouting].
                              OutBoundGetBankAccountByRouting message is also impacted with an additionnal parameter: Option[BankId].
14/07/2020    376be727      Added full support for MS SQL as a mapper databas
13/07/2020    d42dda90      Added props: webui_header_content_url. If we set the props, it will override the id ="table-header" content in default.html
19/06/2020    ea819aab      Added props: refresh_user.interval. default is 30 minutes.
                            This props will set the interval for the internal refresh user process.
29/04/2020    75925d8c      Added props: allow_pre_filled_password. in Sign Up page the default password form field is ****
                            This props can set the field to empty .
29/04/2020    1ba4f3aa      Added props: webui_signup_form_submit_button_value. this will overwrite the submit button value 
                            in the sign up page.
28/04/2020    9b180f2b      Added props: webui_post_consumer_registration_submit_button_value. this will overwrite the submit button value 
                            in the consumer registration page.  
26/04/2020    9b40921c      Added props: use_custom_webapp. default is false. If we set true, we will support the custom obp-api home page
                            all the files of `resources/custom_webapp` will copy to `webapp` folder when obp-api starts.  
                            Added props: webui_signup_form_title_text. this will override the singup page title content. 
                            Added props: webui_signup_body_password_repeat_text. this will overrid the sinup page password text field.
                            Added props: webui_agree_terms_html. this will override all the agree terms content. 
                            Added props: webui_login_button_text. this will overrid the login button content.
20/02/2020    3f04a7a0      Added props: webui_featured_sdks_external_link. default is obp static file: https://static.openbankproject.com/obp/sdks.html. 
19/02/2020    3f04a7a0      Added props: resource_docs_requires_role. default is false. If set it as `true`, then OBP will 
                            check the authentication and CanReadResourceDoc Role for the endpoint: `Get Resource Docs`.
21/11/2019    51f97330      Added props: portal_hostname. default use the same value as hostname. This props is only useful when we split obp to
                            two instances: apis and portal. So portal one need its own hostname, portal_hostname can be used for it.  
18/11/2019    de4aec71      Added props: grpc.server.enabled. default is false. 
18/11/2019    4bd31563      Added props: grpc.server.port. if do not set this props, the grpc port will be set randomly when OBP starts. 
                            And you can call `Get API Configuration` endpoint to see the `grpc_port` there. When you set this props, need to
                            make sure this port is available.  
08/11/2019    13d2e88a      Added props: rest2019_connector_timeout. This set the timeout for all rest-connector methods. If connector do not get 
                            response by the specified seconds, then obp will throw the adapter timeout error.
07/11/2019    015d8420      Added props: webui_agree_privacy_policy_html_text makes this text on the sign up page /user_mgt/sign_up configurable.
                            It has the default html format value. 
04/10/2019    aa9659c7      Added props: es.warehouse.allowed.maximum.pagesize. This is the maximum size in the query for warehouse apis.
                            It has the default value 10000.
03/09/2019    f953386c      Added props: implicitly_convert_ids . it will convert Bank_Plan_Text_Reference to OBP-UUID implicitly.  
21/08/2019    4ac93f1c      Added props: webui_register_consumer_success_message_webpage and webui_register_consumer_success_message_email.
                            These  messages will be shown to developers on the webpage or email, when they register the consumer successfully. 
05/07/2019    7032ce3       Added props: webui_sandbox_introduction, To display the introduction page for sandbox.
                            It supports the markdown format.It will show the introduction OBP-API home page `INTRODUCTION` 
                            page and also for Glossary `Sandbox Introduction`. 
14/06/2019    7a1c453       Added props: sca_phone_api_key and sca_phone_api_secret. We For now, OBP-API use `nexmo` server 
                            as the SMS provider. Please check `nexmo` website, and get the api key and value there.
03/06/2019    5194b48       The table viewimpl is replaced with a table viewdefinition
                            The table viewprivileges is replaced with a table accountaccess
                            Please note that next props must be set up:
                            migration_scripts.execute=true
                            list_of_migration_scripts_to_execute=populateTableViewDefinition,populateTableAccountAccess```
                            In the table migrationscriptlog you can see results of the migration scripts.
                            Please note that 2 backup tables are created as well, something like these 2 below:
                            1. accountaccess_backup_2019_05_17_11_16_32_134
                            2.  viewdefinition_backup_2019_05_17_11_16_31_862
29/04/2019    a6b58a1       Added Props system_environment_property_name_prefix, default is OBP_. This adds the prefix only for the system environment property name, eg: db.driver --> OBP_db.driver
07/07/2018    4944572       Added Props api_instance_id, default is non-persistent UUID 7uy8a7e4-6d02-40e3-a129-0b2bf89de8uh. 
29/06/2018    7422894       Added Props logging.database.queries.enable, default is false. This should enable logging all the database queries in log file.
01/06/2018    a286684       Added Props write_connector_metrics, default is false. This decides whether the connector level metric save or not
29/05/2018    c0d50b5       Added Props kafka.partitions, default is 3. This should match the partitions in Kafka config
08/05/2018    38e8641       Added Props require_scopes, default is false. Api will not use the scope role guards.
02/03/2018    6f9ad08       Added Props documented_server_url which is required for some glossary items
19/02/2018                  Added possibility of Encryption/Decryption of properties in the props file over SSL Private/Public key infrastructure
19/01/2018    189942e       Added 2 way SSL authentication to kafka connection
12/11/2017    9529c3b       Make Payments in 1.2.1 disabled. Internal Accounts API disabled.
20/09/2017                  Upgraded Lift version to 3.1.0. Script scripts/migrate/migrate_0000008.sql has to be executed at existing instances
13/09/2017    1503229       DISABLED API versions v1.0, v1.1, v1.2
09/09/2017    fa3b054       Added Props api_enabled_versions and api_enabled_endpoints
19/04/2017    4033a01       Added remotedata.secret=secret - This should be set to the same value, local and remote (or just local)
28/03/2017                  Added webui_footer2_logo_left_url and webui_footer2_middle_text - for bottom footer, default=""
28/03/2017                  Added Props webui_top_text which is used by default.html (default="")
22/03/2017    51d1742       Added Props webui_api_manager_url which is used by button on home page.
21/03/2017                  Added Props authUser.skipEmailValidation . This defaults to true to maintain current behaviour
21/03/2017    c5f6b02       Added mail.api.consumer.registered.notification.send.sensistive to Props (default is false)
17/03/2017                  Added the following to sample.props.template (name change): #webui_post_consumer_registration_more_info_url =
17/03/2017                  Added the following to sample.props.template (name change): #webui_post_consumer_registration_more_info_text =
08/03/2017    d8b6907       added new pair to props : post_consumer_registration_more_info_url, post_consumer_registration_more_info_text , details see ticket #433
20/02/2017    d8b6907       added new pair to props : # If true, get counterparties from OBP db, else put message on Kafka queue. <--> get_counterparties_from_OBP_DB = true
05/04/2017                  added 8 new caching props to sample.props.template which start with connector.cache.ttl.seconds.* and end with function names (getBank, getBanks, getAccount, getAccounts, getTransaction, getTransactions, getCounterpartyFromTransaction, getCounterpartiesFromTransaction). If it's omitted default value is 0 i.e. no caching.
02/05/2017    3084827       added 1 new caching props to sample.props.template api.cache.ttl.seconds.APIMethods121.getTransactions. If it's omitted default value is 0 i.e. no caching. This cacahe is from API level.
10/05/2017    7f95a5c       added allow_public_views=false, we will not create the public views and will not access them (if public views are exsiting)when it is false.
17/07/2017    1530231       added account_id.length=64, this will set all relevant accountid length to 64, when create new sandbox.  
17/02/2016    e3bead1       Added Props defaultBank.bank_id. Default Bank. Incase the server wants to support a default bank so developers don't have to specify BANK_ID. The default value is OBP.
```


6f9ad08
