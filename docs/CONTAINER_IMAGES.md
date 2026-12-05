# OBP container images

Please take with a pinch of salt.

For discussion.

S.R. Dec 5, 2026

## Summary

We already build our own container images for most OBP components, it seems.
Our own Linux base images? that would make us responsible for patching a Linux distribution, which the maintainers of the base images already do for us.
Have a more consistent set of images? one family of base images, pinned and rebuilt when they are patched, all scanned, all running as a non-root user, and all published with a list of what is inside.

## Kubernetes and Podman

With containerised deployments, the image is what a bank actually runs. There is no server to log in to and patch: an image is fixed when it is built, so its security is only as good as its last rebuild. Kubernetes and Podman also check more about an image than a plain Docker host does:

1. **Running as root.** The Kubernetes "restricted" Pod Security Standard, which many banks' clusters enforce, refuses containers that run as root. Rootless Podman lessens the risk of root inside a container, but Kubernetes does not.
2. **Signatures.** A cluster can refuse images that are not signed by us (for example with the Sigstore policy controller or Kyverno). We already sign, so this mostly needs documenting.
3. **Repeatable rollouts.** A rollout or rollback should use exactly the image that was tested, which means deploying by digest, not by a moving tag such as `latest`.
4. **Deployment files.** Only OBP-Stripe has Kubernetes files (`k8s/deployment.yaml`). The other components have none, so each deployment writes its own, including health checks.

## What we have today (December 2026)

This is based on the Dockerfiles and GitHub Actions workflows in each component's source code, as of early December 2026.

| Component                                                     | Image built in CI                        | Signed (cosign) | Scanned (Trivy) | Base image (runtime)                        | Runs as non-root          |
| ------------------------------------------------------------- | ---------------------------------------- | --------------- | --------------- | ------------------------------------------- | ------------------------- |
| OBP-API                                                       | yes, every branch (after all tests pass) | yes             | yes             | `eclipse-temurin:25-jre-alpine`             | yes                       |
| OBP-Frontend (Portal, API Manager, Cohort, Sandbox Populator) | yes, `main`                              | yes             | no              | `node:22-alpine`                            | no                        |
| OBP-Frontend (Conformator, Conformator runner)                | no (Dockerfiles exist, not in CI)        | no              | no              | `node:22-alpine`                            | no                        |
| OBP-OIDC                                                      | yes, `main`                              | yes             | no              | `gcr.io/distroless/java17-debian11`         | no                        |
| OBP-MCP                                                       | yes, `main`                              | yes             | no              | `python:3.12-slim`                          | no                        |
| Opey II                                                       | yes, `main`                              | yes             | no              | `python:3.12.7-slim-bookworm`               | no                        |
| API Explorer II                                               | yes, every branch                        | yes             | no              | `node:lts-slim` and `ubi9/nginx-120`        | no                        |
| OBP-Keycloak-Provider                                         | yes, every branch                        | yes             | no              | `quay.io/keycloak/keycloak`                 | yes (Keycloak's own user) |
| OBP-Stripe                                                    | no                                       | no              | no              | `gcr.io/distroless/static-debian12:nonroot` | yes                       |
| OBP-Bank-Node                                                 | no                                       | no              | no              | `debian:bookworm-slim`                      | yes                       |

All images built in CI are pushed to Docker Hub. OBP-API also scans its Maven dependencies on every change to a `pom.xml`. Dependabot is set up in three repositories, but only for GitHub Actions and Maven, not for base images.

## Issues

1. **Five different base image families.** Alpine, Debian slim, Google distroless, Red Hat UBI and Keycloak's image. Each has its own update rhythm and its own kind of CVE report, so it is hard to see at a glance which images need rebuilding.
2. **Base images are referenced by tag, not by digest.** `node:22-alpine` or `node:lts-slim` can point at a different image tomorrow. Two builds of the same commit can differ, and nothing tells us when a base image has been patched.
3. **Images are rebuilt only when our code changes.** If a base image gets a security fix but the repository is quiet, our published image keeps the old, vulnerable version.
4. **Only OBP-API is scanned.** The other images are published without a Trivy scan.
5. **Most images run as root.** The Node and Python images, API Explorer II and OBP-OIDC do not set a user. Running as root is not a vulnerability by itself, but it makes any other vulnerability worse, and Kubernetes clusters with strict policies refuse such containers.
6. **OBP-OIDC uses an old base.** `distroless/java17-debian11` is built on Debian 11, which no longer gets regular security updates, and Java 17 is behind OBP-API's Java 25.
7. **No SBOMs.** No image is published with an SBOM (a machine-readable list of the packages inside). Banks, central banks and procurement teams increasingly ask for one.
8. **Different publishing rules.** Some repositories publish from `main` only, some from every branch, and the Conformator images and OBP-Stripe are not published at all.

## Recommendations

1. **Choose one base image family** for each runtime (Java, Node, Python, static binaries). Distroless is the closest to what we use now and has non-root variants. Chainguard images and Docker Hardened Images go further, with very few known CVEs, and are worth comparing.
2. **Pin base images by digest** (`node:22-alpine@sha256:...`) and let Renovate or Dependabot (with the `docker` package ecosystem) open a pull request when the base image changes. Merging that pull request rebuilds and republishes the image.
3. **Rebuild on a schedule as well**, for example weekly, so that a quiet repository still picks up base image fixes.
4. **Scan every image with Trivy** after it is built, as OBP-API already does, and fail the build on critical findings that have a fix available.
5. **Run every image as a non-root user.** The official Node images already include a `node` user; Python images need one added; distroless has `:nonroot` variants.
6. **Move OBP-OIDC to a current base** (Debian 12 distroless, and the same Java version as OBP-API if its libraries allow it).
7. **Publish an SBOM with each image**, generated by Syft or `docker buildx --sbom`, and attach it to the image with cosign, alongside the existing signature.
8. **Use one shared GitHub Actions workflow** for building, scanning, signing and publishing, called from each repository. Every image then follows the same rules, and an improvement is made once.
9. **Agree when images are published**: for example, every push to the main branch and every release tag, but not every feature branch.
10. **Publish Kubernetes files for each component**, as OBP-Stripe does: at least a Deployment with health checks, the non-root security settings and the environment variables it needs. A Helm chart can come later if deployments ask for one.

## Not recommended

- **Building our own Linux base images.** We would have to track security fixes for every package in the distribution and rebuild promptly, forever. The base image maintainers already do this, and do it faster than we could.
- **One image containing several OBP components.** Separate images can be updated, scaled and scanned independently. OBP-Frontend already builds one image per app, which is right.
