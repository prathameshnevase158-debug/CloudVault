import React, {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import { createRoot } from "react-dom/client";
import {
  BrowserRouter,
  Routes,
  Route,
  Navigate,
  Link,
  useNavigate,
  useLocation,
} from "react-router-dom";
import {
  QueryClient,
  QueryClientProvider,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useDropzone } from "react-dropzone";
import { request, api } from "./services/api";
import "./styles/index.css";

const qc = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15000,
      retry: 1,
    },
  },
});

const Auth = createContext(null);

const useAuth = () => useContext(Auth);

function AuthProvider({ children }) {
  const [user, setUser] = useState(() =>
    JSON.parse(localStorage.getItem("user") || "null")
  );

  // Complete the Google OAuth redirect: the backend returns a short-lived JWT
  // in the URL fragment so it is not sent in HTTP referrer headers.
  useEffect(() => {
    const hash = window.location.hash;
    if (!hash.startsWith("#token=")) return;
    const token = new URLSearchParams(hash.slice(1)).get("token");
    if (!token) return;
    localStorage.setItem("token", token);
    window.history.replaceState({}, document.title, window.location.pathname);
    request("get", "/auth/me")
      .then((profile) => {
        localStorage.setItem("user", JSON.stringify(profile));
        setUser(profile);
        window.location.replace("/drive");
      })
      .catch(() => {
        localStorage.removeItem("token");
        localStorage.removeItem("user");
        setUser(null);
      });
  }, []);

  const login = (data) => {
    localStorage.setItem("token", data.token);
    localStorage.setItem("user", JSON.stringify(data.user));
    setUser(data.user);
  };

  const logout = async () => {
    try {
      await request("post", "/auth/logout");
    } catch {
      // Ignore logout API failure and clear local session.
    } finally {
      localStorage.removeItem("token");
      localStorage.removeItem("user");
      setUser(null);
    }
  };

  return (
    <Auth.Provider value={{ user, login, logout }}>
      {children}
    </Auth.Provider>
  );
}

function AuthPage({ register = false }) {
  const nav = useNavigate();
  const { login } = useAuth();

  const [form, setForm] = useState({
    name: "",
    email: "",
    password: "",
  });

  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError("");

    try {
      const response = await request(
        "post",
        `/auth/${register ? "register" : "login"}`,
        form
      );

      login(response);
      nav("/drive");
    } catch (e) {
      setError(
        e.response?.data?.message || "Unable to authenticate"
      );
    } finally {
      setBusy(false);
    }
  };

  const apiBase =
    import.meta.env.VITE_API_URL || "http://localhost:8080/api";

  return (
    <main className="min-h-screen grid place-items-center bg-gradient-to-br from-blue-50 to-indigo-100 p-4">
      <form
        onSubmit={submit}
        className="w-full max-w-md rounded-2xl bg-white p-8 shadow-xl"
      >
        <h1 className="text-3xl font-bold text-blue-700">
          ☁ CloudVault
        </h1>

        <p className="mb-6 mt-1 text-slate-500">
          Secure cloud storage and sharing
        </p>

        {register && (
          <input
            className="mb-3 w-full"
            placeholder="Full name"
            required
            value={form.name}
            onChange={(e) =>
              setForm({
                ...form,
                name: e.target.value,
              })
            }
          />
        )}

        <input
          className="mb-3 w-full"
          type="email"
          placeholder="Email"
          required
          value={form.email}
          onChange={(e) =>
            setForm({
              ...form,
              email: e.target.value,
            })
          }
        />

        <input
          className="mb-3 w-full"
          type="password"
          minLength="8"
          placeholder="Password (8+ characters)"
          required
          value={form.password}
          onChange={(e) =>
            setForm({
              ...form,
              password: e.target.value,
            })
          }
        />

        {error && (
          <p className="mb-3 rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {error}
          </p>
        )}

        <button
          disabled={busy}
          className="w-full rounded-lg bg-blue-600 py-2.5 text-white disabled:opacity-50"
        >
          {busy
            ? "Please wait..."
            : register
            ? "Create account"
            : "Sign in"}
        </button>

        {import.meta.env.VITE_ENABLE_GOOGLE_AUTH === "true" && (
          <a
            className="mt-3 block text-center text-sm text-blue-600"
            href={`${apiBase}/../oauth2/authorization/google`}
          >
            Continue with Google
          </a>
        )}

        <p className="mt-4 text-center text-sm">
          {register ? "Already have an account?" : "New here?"}{" "}
          <Link
            className="text-blue-600"
            to={register ? "/login" : "/register"}
          >
            {register ? "Sign in" : "Register"}
          </Link>
        </p>
      </form>
    </main>
  );
}

const nav = [
  ["My Drive", "/drive", "☁"],
  ["Shared", "/shared", "↗"],
  ["Starred", "/starred", "★"],
  ["Trash", "/trash", "♻"],
  ["Activity", "/activity", "◷"],
  ["Tags", "/tags", "#"],
  ["Storage", "/storage", "▣"],
];

function Protected({ children }) {
  return useAuth().user ? (
    children
  ) : (
    <Navigate to="/login" replace />
  );
}

function Layout({ children }) {
  const { user, logout } = useAuth();
  const loc = useLocation();

  return (
    <div className="min-h-screen md:flex">
      <aside className="bg-slate-950 p-4 text-slate-200 md:min-h-screen md:w-64 md:p-5">
        <div className="mb-7 text-xl font-bold text-white">
          ☁ CloudVault
        </div>

        {nav.map(([name, path, icon]) => (
          <Link
            key={path}
            className={`mb-1 flex items-center gap-3 rounded-lg px-3 py-2 ${
              loc.pathname === path
                ? "bg-blue-600 text-white"
                : "hover:bg-slate-800"
            }`}
            to={path}
          >
            <span>{icon}</span>
            {name}
          </Link>
        ))}

        <div className="mt-8 border-t border-slate-800 pt-4">
          <div className="truncate text-sm">
            {user?.displayName || user?.name}
          </div>

          <div className="truncate text-xs text-slate-500">
            {user?.email}
          </div>

          <button
            className="mt-3 text-sm text-slate-400 hover:text-white"
            onClick={logout}
          >
            Sign out
          </button>
        </div>
      </aside>

      <main className="min-w-0 flex-1 bg-slate-50 p-4 md:p-8">
        {children}
      </main>
    </div>
  );
}

function Header({ title, children }) {
  return (
    <header className="mb-6 flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 className="text-2xl font-bold">{title}</h2>
        <p className="text-sm text-slate-500">
          Manage your files securely
        </p>
      </div>

      {children}
    </header>
  );
}

function Modal({
  title,
  onClose,
  children,
  wide = false,
}) {
  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-slate-950/50 p-4">
      <div
        className={`max-h-[90vh] w-full overflow-auto rounded-2xl bg-white p-6 shadow-2xl ${
          wide ? "max-w-3xl" : "max-w-lg"
        }`}
      >
        <div className="mb-4 flex items-center justify-between">
          <h3 className="text-lg font-bold">{title}</h3>

          <button
            onClick={onClose}
            className="text-2xl text-slate-400"
          >
            ×
          </button>
        </div>

        {children}
      </div>
    </div>
  );
}

function Upload({ parentId, onDone }) {
  const [msg, setMsg] = useState("");

  const onDrop = async ([file]) => {
    if (!file) return;

    setMsg(`Preparing ${file.name}...`);

    try {
      const init = await request(
        "post",
        "/files/init-upload",
        {
          name: file.name,
          contentType:
            file.type || "application/octet-stream",
          size: file.size,
          parentId,
        }
      );

      await api.put(init.uploadUrl, file, {
        headers: {
          "Content-Type":
            file.type || "application/octet-stream",
        },
        onUploadProgress: (e) => {
          const percent = Math.round(
            (e.loaded / (e.total || file.size)) * 100
          );

          setMsg(`Uploading ${percent}%`);
        },
      });

      await request(
        "post",
        "/files/complete-upload",
        {
          name: file.name,
          contentType:
            file.type || "application/octet-stream",
          size: file.size,
          storageKey: init.storageKey,
          parentId,
        }
      );

      setMsg("Upload complete ✓");
      onDone();
    } catch (e) {
      setMsg(
        e.response?.data?.message ||
          "Upload failed"
      );
    }
  };

  const {
    getRootProps,
    getInputProps,
    isDragActive,
  } = useDropzone({
    onDrop,
    multiple: false,
  });

  return (
    <div
      {...getRootProps()}
      className={`rounded-xl border-2 border-dashed p-6 text-center ${
        isDragActive
          ? "border-blue-500 bg-blue-50"
          : "border-slate-300 bg-white hover:border-blue-400"
      }`}
    >
      <input {...getInputProps()} />

      <div className="text-lg font-semibold">
        {isDragActive
          ? "Drop it here"
          : "Drag & drop a file here"}
      </div>

      <div className="text-sm text-slate-500">
        or click to browse
      </div>

      <div className="mt-2 text-sm text-blue-600">
        {msg}
      </div>
    </div>
  );
}

function Drive() {
  const [folder, setFolder] = useState(null);
  const [name, setName] = useState("");
  const [q, setQ] = useState("");
  const [type, setType] = useState("");
  const [tagId, setTagId] = useState("");
  const [sort, setSort] = useState("updatedAt");
  const [direction, setDirection] = useState("desc");
  const [view, setView] = useState("grid");
  const [page, setPage] = useState(0);

  const client = useQueryClient();

  const rootFolders = useQuery({
    queryKey: ["root-folders"],
    queryFn: () => request("get", "/folders"),
  });

  const tags = useQuery({
    queryKey: ["tags"],
    queryFn: () => request("get", "/tags"),
  });

  const params = new URLSearchParams({
    q,
    type,
    sort,
    direction,
    page,
    size: "18",
  });

  if (tagId) {
    params.set("tagId", tagId);
  }

  const data = useQuery({
    queryKey: [
      "drive",
      folder,
      q,
      type,
      tagId,
      sort,
      direction,
      page,
    ],
    queryFn: () =>
      folder
        ? request("get", `/folders/${folder}`)
        : request("get", `/files?${params}`),
  });

  const make = async () => {
    if (!name.trim()) return;

    await request("post", "/folders", {
      name: name.trim(),
      parentId: folder,
    });

    setName("");

    client.invalidateQueries({
      queryKey: ["drive", folder],
    });

    client.invalidateQueries({
      queryKey: ["root-folders"],
    });
  };

  const result = folder
    ? data.data?.files || []
    : data.data?.content || [];

  const dirs = folder
    ? data.data?.folders || []
    : rootFolders.data || [];

  const crumbs = folder
    ? data.data?.breadcrumbs || []
    : [];

  return (
    <Layout>
      <Header
        title={
          folder
            ? data.data?.folder?.name || "Folder"
            : "My Drive"
        }
      >
        <div className="flex gap-2">
          <button
            className="rounded-lg border bg-white px-3 py-2"
            onClick={() =>
              setView(
                view === "grid" ? "list" : "grid"
              )
            }
          >
            {view === "grid" ? "☰ List" : "▦ Grid"}
          </button>
        </div>
      </Header>

      <div className="mb-4 flex flex-wrap gap-2">
        <input
          value={name}
          onChange={(e) => setName(e.target.value)}
          onKeyDown={(e) =>
            e.key === "Enter" && make()
          }
          placeholder="New folder name"
        />

        <button
          onClick={make}
          className="rounded-lg bg-blue-600 px-4 text-white"
        >
          + Folder
        </button>

        <input
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            setPage(0);
          }}
          placeholder="Search files"
          className="min-w-48 flex-1"
        />

        <select
          value={type}
          onChange={(e) => {
            setType(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All types</option>
          <option value="image/">Images</option>
          <option value="application/pdf">
            PDF
          </option>
        </select>

        <select
          value={tagId}
          onChange={(e) => {
            setTagId(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All tags</option>

          {tags.data?.map((tag) => (
            <option key={tag.id} value={tag.id}>
              {tag.name}
            </option>
          ))}
        </select>

        <select
          value={sort}
          onChange={(e) =>
            setSort(e.target.value)
          }
        >
          <option value="updatedAt">
            Updated
          </option>
          <option value="name">Name</option>
          <option value="size">Size</option>
          <option value="createdAt">
            Created
          </option>
        </select>

        <button
          className="rounded-lg border bg-white px-3"
          onClick={() =>
            setDirection(
              direction === "asc"
                ? "desc"
                : "asc"
            )
          }
        >
          {direction === "asc" ? "↑" : "↓"}
        </button>
      </div>

      {crumbs.length > 0 && (
        <div className="mb-4 flex flex-wrap gap-1 text-sm">
          <button
            className="text-blue-600"
            onClick={() => setFolder(null)}
          >
            My Drive
          </button>

          {crumbs.map((crumb) => (
            <React.Fragment key={crumb.id}>
              <span>/</span>

              <button
                className="text-blue-600"
                onClick={() =>
                  setFolder(crumb.id)
                }
              >
                {crumb.name}
              </button>
            </React.Fragment>
          ))}
        </div>
      )}

      <Upload
        parentId={folder}
        onDone={() =>
          client.invalidateQueries({
            queryKey: ["drive", folder],
          })
        }
      />

      {data.isLoading ? (
        <div className="p-10 text-center text-slate-500">
          Loading...
        </div>
      ) : (
        <>
          <div
            className={`mt-6 ${
              view === "grid"
                ? "grid gap-4 sm:grid-cols-2 lg:grid-cols-3"
                : "space-y-2"
            }`}
          >
            {dirs.map((item) => (
              <FolderCard
                key={item.id}
                item={item}
                onOpen={() => setFolder(item.id)}
                onRefresh={() =>
                  client.invalidateQueries({
                    queryKey: ["drive", folder],
                  })
                }
              />
            ))}

            {result.map((item) => (
              <FileCard
                key={item.id}
                item={item}
              />
            ))}
          </div>

          {!folder && (
            <div className="mt-5">
              <Pagination
                page={page}
                setPage={setPage}
                more={!data.data?.last}
              />
            </div>
          )}
        </>
      )}
    </Layout>
  );
}

function FolderCard({
  item,
  onOpen,
  onRefresh,
}) {
  const [edit, setEdit] = useState(false);
  const [value, setValue] = useState(item.name);

  const save = async () => {
    await request(
      "patch",
      `/items/FOLDER/${item.id}`,
      {
        name: value,
      }
    );

    setEdit(false);
    onRefresh();
  };

  const trash = async () => {
    if (
      confirm(
        `Move ${item.name} to Trash?`
      )
    ) {
      await request(
        "delete",
        `/folders/${item.id}`
      );

      onRefresh();
    }
  };

  return (
    <div className="rounded-xl bg-white p-4 shadow-sm">
      <button
        className="w-full text-left"
        onDoubleClick={onOpen}
        onClick={onOpen}
      >
        📁 <b>{item.name}</b>
      </button>

      {edit ? (
        <div className="mt-2 flex gap-2">
          <input
            value={value}
            onChange={(e) =>
              setValue(e.target.value)
            }
          />

          <button onClick={save}>
            Save
          </button>
        </div>
      ) : (
        <div className="mt-2 flex gap-3 text-xs">
          <button
            className="text-blue-600"
            onClick={() => setEdit(true)}
          >
            Rename
          </button>

          <button
            className="text-red-600"
            onClick={trash}
          >
            Trash
          </button>
        </div>
      )}
    </div>
  );
}

function FileCard({ item }) {
  const [modal, setModal] = useState("");
  const [starred, setStarred] = useState(
    Boolean(item.starred)
  );
  const [versionFile, setVersionFile] =
    useState(null);

  const labels = useQuery({
    queryKey: ["item-tags", item.id],
    queryFn: () =>
      request(
        "get",
        `/items/FILE/${item.id}/tags`
      ),
  });

  const del = async () => {
    if (
      confirm(
        `Move ${item.name} to Trash?`
      )
    ) {
      await request(
        "delete",
        `/files/${item.id}`
      );

      location.reload();
    }
  };

  const toggleStar = async () => {
    await request(
      starred ? "delete" : "post",
      `/items/FILE/${item.id}/star`
    );

    setStarred(!starred);
  };

  const uploadVersion = async () => {
    if (!versionFile) return;

    try {
      const init = await request(
        "post",
        `/files/${item.id}/versions/init-upload`,
        {
          name: versionFile.name,
          contentType:
            versionFile.type ||
            "application/octet-stream",
          size: versionFile.size,
        }
      );

      await api.put(
        init.uploadUrl,
        versionFile,
        {
          headers: {
            "Content-Type":
              versionFile.type ||
              "application/octet-stream",
          },
        }
      );

      await request(
        "post",
        `/files/${item.id}/versions/complete`,
        {
          contentType:
            versionFile.type ||
            "application/octet-stream",
          size: versionFile.size,
          storageKey: init.storageKey,
        }
      );

      setVersionFile(null);
      setModal("versions");
    } catch (e) {
      alert(
        e.response?.data?.message ||
          "Version upload failed"
      );
    }
  };

  const download = async () => {
    const response = await request(
      "get",
      `/files/${item.id}/download`
    );

    window.open(
      response.url,
      "_blank",
      "noopener,noreferrer"
    );
  };

  const rename = async () => {
    const newName = prompt(
      "New file name",
      item.name
    );

    if (
      newName &&
      newName !== item.name
    ) {
      await request(
        "patch",
        `/items/FILE/${item.id}`,
        {
          name: newName,
        }
      );

      location.reload();
    }
  };

  const move = async () => {
    const id = prompt(
      "Destination folder ID (leave empty for My Drive)"
    );

    await request(
      "patch",
      `/items/FILE/${item.id}`,
      {
        parentId: id || null,
      }
    );

    location.reload();
  };

  return (
    <div className="rounded-xl bg-white p-4 shadow-sm">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <div className="truncate">
            📄 <b>{item.name}</b>
          </div>

          <p className="text-xs text-slate-500">
            {formatBytes(item.size)} · v
            {item.version || 1}
          </p>
        </div>

        <button
          onClick={toggleStar}
          className="text-xl"
        >
          {starred ? "★" : "☆"}
        </button>
      </div>

      <div className="my-2 flex flex-wrap gap-1">
        {labels.data?.map((tag) => (
          <span
            key={tag.id}
            className="rounded-full px-2 py-0.5 text-xs text-white"
            style={{
              background: tag.color,
            }}
          >
            {tag.name}
          </span>
        ))}
      </div>

      <div className="flex flex-wrap gap-x-3 gap-y-2 text-sm">
        <button
          className="text-blue-600"
          onClick={download}
        >
          Download
        </button>

        {(
          item.contentType || ""
        ).startsWith("image/") ||
        item.contentType ===
          "application/pdf" ? (
          <button
            className="text-blue-600"
            onClick={() =>
              setModal("preview")
            }
          >
            Preview
          </button>
        ) : null}

        <button
          className="text-blue-600"
          onClick={rename}
        >
          Rename
        </button>

        <button
          className="text-blue-600"
          onClick={move}
        >
          Move
        </button>

        <button
          className="text-blue-600"
          onClick={() =>
            setModal("share")
          }
        >
          Share
        </button>

        <button
          className="text-blue-600"
          onClick={() =>
            setModal("link")
          }
        >
          Public link
        </button>

        <button
          className="text-blue-600"
          onClick={() =>
            setModal("tags")
          }
        >
          Tags
        </button>

        <button
          className="text-blue-600"
          onClick={() =>
            setModal("versions")
          }
        >
          Versions
        </button>

        <label className="cursor-pointer text-blue-600">
          New version

          <input
            type="file"
            className="hidden"
            onChange={(e) =>
              setVersionFile(
                e.target.files?.[0] ||
                  null
              )
            }
          />
        </label>

        {versionFile && (
          <button
            className="text-blue-600"
            onClick={uploadVersion}
          >
            Upload version
          </button>
        )}

        <button
          className="text-red-600"
          onClick={del}
        >
          Trash
        </button>
      </div>

      {modal === "share" && (
        <ShareModal
          item={item}
          onClose={() => setModal("")}
        />
      )}

      {modal === "link" && (
        <LinkModal
          item={item}
          onClose={() => setModal("")}
        />
      )}

      {modal === "tags" && (
        <TagModal
          item={item}
          onClose={() => setModal("")}
        />
      )}

      {modal === "versions" && (
        <VersionModal
          item={item}
          onClose={() => setModal("")}
        />
      )}

      {modal === "preview" && (
        <PreviewModal
          item={item}
          onClose={() => setModal("")}
        />
      )}
    </div>
  );
}

function ShareModal({ item, onClose }) {
  const [email, setEmail] = useState("");
  const [role, setRole] =
    useState("VIEWER");
  const [shares, setShares] = useState([]);
  const [msg, setMsg] = useState("");

  const load = () =>
    request(
      "get",
      `/shares/FILE/${item.id}`
    ).then(setShares);

  useEffect(() => {
    load();
  }, []);

  const submit = async (e) => {
    e.preventDefault();

    try {
      await request("post", "/shares", {
        type: "FILE",
        itemId: item.id,
        email,
        role,
      });

      setEmail("");
      setMsg("Shared ✓");
      load();
    } catch (e) {
      setMsg(
        e.response?.data?.message ||
          "Unable to share"
      );
    }
  };

  const revoke = async (id) => {
    await request(
      "delete",
      `/shares/${id}`
    );

    load();
  };

  return (
    <Modal
      title={`Share ${item.name}`}
      onClose={onClose}
    >
      <form
        onSubmit={submit}
        className="space-y-3"
      >
        <input
          className="w-full"
          type="email"
          required
          placeholder="Recipient email"
          value={email}
          onChange={(e) =>
            setEmail(e.target.value)
          }
        />

        <select
          className="w-full"
          value={role}
          onChange={(e) =>
            setRole(e.target.value)
          }
        >
          <option value="VIEWER">
            Viewer
          </option>

          <option value="EDITOR">
            Editor
          </option>
        </select>

        <button className="rounded bg-blue-600 px-4 py-2 text-white">
          Share
        </button>
      </form>

      {msg && (
        <p className="mt-2 text-sm">
          {msg}
        </p>
      )}

      <h4 className="mt-6 font-semibold">
        Current shares
      </h4>

      {shares.map((share) => (
        <div
          className="mt-2 flex justify-between border-b py-2 text-sm"
          key={share.id}
        >
          <span>
            {share.email} · {share.role}
          </span>

          <button
            className="text-red-600"
            onClick={() =>
              revoke(share.id)
            }
          >
            Revoke
          </button>
        </div>
      ))}
    </Modal>
  );
}

function LinkModal({ item, onClose }) {
  const [expiry, setExpiry] =
    useState("");
  const [password, setPassword] =
    useState("");
  const [links, setLinks] = useState([]);
  const [created, setCreated] =
    useState("");

  const load = () =>
    request(
      "get",
      `/public-links/FILE/${item.id}`
    ).then(setLinks);

  useEffect(() => {
    load();
  }, []);

  const create = async () => {
    const response = await request(
      "post",
      "/public-links",
      {
        type: "FILE",
        itemId: item.id,
        expiresAt: expiry
          ? new Date(
              expiry
            ).toISOString()
          : null,
        password: password || null,
      }
    );

    setCreated(
      `${window.location.origin}/public/${response.token}`
    );

    setPassword("");
    load();
  };

  const revoke = async (id) => {
    await request(
      "delete",
      `/public-links/${id}`
    );

    load();
  };

  return (
    <Modal
      title="Public share links"
      onClose={onClose}
    >
      <div className="space-y-3">
        <input
          className="w-full"
          type="datetime-local"
          value={expiry}
          onChange={(e) =>
            setExpiry(e.target.value)
          }
        />

        <input
          className="w-full"
          placeholder="Optional password"
          value={password}
          onChange={(e) =>
            setPassword(e.target.value)
          }
        />

        <button
          onClick={create}
          className="rounded bg-blue-600 px-4 py-2 text-white"
        >
          Generate link
        </button>

        {created && (
          <input
            readOnly
            className="w-full"
            value={created}
          />
        )}
      </div>

      <div className="mt-5">
        {links.map((link) => (
          <div
            key={link.id}
            className="flex justify-between border-b py-2 text-sm"
          >
            <span>
              {link.revoked
                ? "Revoked"
                : link.expiresAt
                ? `Expires ${new Date(
                    link.expiresAt
                  ).toLocaleString()}`
                : "No expiry"}
            </span>

            {!link.revoked && (
              <button
                className="text-red-600"
                onClick={() =>
                  revoke(link.id)
                }
              >
                Revoke
              </button>
            )}
          </div>
        ))}
      </div>
    </Modal>
  );
}

function TagModal({ item, onClose }) {
  const client = useQueryClient();

  const tags = useQuery({
    queryKey: ["tags"],
    queryFn: () =>
      request("get", "/tags"),
  });

  const assigned = useQuery({
    queryKey: [
      "item-tags",
      item.id,
    ],
    queryFn: () =>
      request(
        "get",
        `/items/FILE/${item.id}/tags`
      ),
  });

  const ids = new Set(
    assigned.data?.map(
      (tag) => tag.id
    ) || []
  );

  const add = async (id) => {
    await request(
      "post",
      `/items/FILE/${item.id}/tags/${id}`
    );

    assigned.refetch();

    client.invalidateQueries({
      queryKey: ["drive"],
    });
  };

  const remove = async (id) => {
    await request(
      "delete",
      `/items/FILE/${item.id}/tags/${id}`
    );

    assigned.refetch();

    client.invalidateQueries({
      queryKey: ["drive"],
    });
  };

  return (
    <Modal
      title={`Labels · ${item.name}`}
      onClose={onClose}
    >
      <div className="mb-4 flex flex-wrap gap-2">
        {assigned.data?.map((tag) => (
          <button
            key={tag.id}
            onClick={() =>
              remove(tag.id)
            }
            className="rounded-full px-3 py-1 text-sm text-white"
            style={{
              background: tag.color,
            }}
          >
            {tag.name} ×
          </button>
        ))}
      </div>

      {tags.data
        ?.filter(
          (tag) => !ids.has(tag.id)
        )
        .map((tag) => (
          <button
            key={tag.id}
            onClick={() =>
              add(tag.id)
            }
            className="mb-2 block w-full rounded border p-2 text-left hover:bg-slate-50"
          >
            + {tag.name}
          </button>
        ))}
    </Modal>
  );
}

function VersionModal({
  item,
  onClose,
}) {
  const q = useQuery({
    queryKey: [
      "versions",
      item.id,
    ],
    queryFn: () =>
      request(
        "get",
        `/files/${item.id}/versions`
      ),
  });

  const [busy, setBusy] =
    useState(false);

  const restore = async (id) => {
    setBusy(true);

    try {
      await request(
        "post",
        `/files/${item.id}/versions/${id}/restore`
      );

      q.refetch();
    } finally {
      setBusy(false);
    }
  };

  const downloadVersion = async (
    id
  ) => {
    const response = await request(
      "get",
      `/files/${item.id}/versions/${id}/download`
    );

    window.open(
      response.url,
      "_blank",
      "noopener,noreferrer"
    );
  };

  return (
    <Modal
      title={`Version history · ${item.name}`}
      onClose={onClose}
      wide
    >
      {busy && (
        <p className="mb-3 text-blue-600">
          Working...
        </p>
      )}

      {q.data?.map((version) => (
        <div
          key={version.id}
          className="flex items-center justify-between border-b py-3 text-sm"
        >
          <span>
            <b>v{version.version}</b> ·{" "}
            {formatBytes(version.size)} ·{" "}
            {version.createdAt
              ? new Date(
                  version.createdAt
                ).toLocaleString()
              : ""}
            {version.uploader
              ? ` · ${version.uploader}`
              : ""}
          </span>

          <span>
            <button
              className="mr-3 text-blue-600"
              onClick={() =>
                downloadVersion(
                  version.id
                )
              }
            >
              Download
            </button>

            <button
              className="text-blue-600"
              onClick={() =>
                restore(version.id)
              }
            >
              Restore
            </button>
          </span>
        </div>
      ))}
    </Modal>
  );
}

function PreviewModal({
  item,
  onClose,
}) {
  const q = useQuery({
    queryKey: [
      "preview",
      item.id,
    ],
    queryFn: () =>
      request(
        "get",
        `/files/${item.id}/download`
      ),
  });

  return (
    <Modal
      title={item.name}
      onClose={onClose}
      wide
    >
      {q.isLoading ? (
        <p>Loading preview...</p>
      ) : item.contentType?.startsWith(
          "image/"
        ) ? (
        <img
          alt={item.name}
          src={q.data?.url}
          className="max-h-[70vh] w-full object-contain"
        />
      ) : (
        <iframe
          title={item.name}
          src={q.data?.url}
          className="h-[70vh] w-full rounded"
        />
      )}
    </Modal>
  );
}

function SimplePage({ kind }) {
  const q = useQuery({
    queryKey: [kind],
    queryFn: () =>
      request(
        "get",
        kind === "activity"
          ? "/activities?page=0"
          : `/${kind}`
      ),
  });

  const payload = q.data;

  let items = [];

  if (kind === "trash") {
    items = [
      ...(payload?.folders || []),
      ...(payload?.files || []),
    ];
  } else if (kind === "storage") {
    items = [];
  } else {
    items = Array.isArray(payload)
      ? payload
      : payload?.content || [];
  }

  const action = async (
    itemType,
    id,
    verb
  ) => {
    if (verb === "restore") {
      await request(
        "post",
        `/items/${itemType}/${id}/restore`
      );
    }

    if (verb === "delete") {
      await request(
        "delete",
        itemType === "FILE"
          ? `/files/${id}/permanent`
          : `/folders/${id}/permanent`
      );
    }

    if (verb === "star") {
      await request(
        "post",
        `/items/${itemType}/${id}/star`
      );
    }

    if (verb === "unstar") {
      await request(
        "delete",
        `/items/${itemType}/${id}/star`
      );
    }

    q.refetch();
  };

  return (
    <Layout>
      <Header
        title={
          kind === "activity"
            ? "Activity logs"
            : kind === "storage"
            ? "Storage & plans"
            : kind
        }
      />

      {kind === "storage" ? (
        <StoragePage data={payload} />
      ) : kind === "activity" ? (
        <ActivityTable items={items} />
      ) : (
        <div className="overflow-x-auto rounded-xl bg-white shadow">
          <table className="w-full text-left">
            <thead className="bg-slate-100">
              <tr>
                <th className="p-3">
                  Name
                </th>

                <th className="p-3">
                  Type
                </th>

                <th className="p-3">
                  Actions
                </th>
              </tr>
            </thead>

            <tbody>
              {items.map((item) => (
                <tr
                  className="border-t"
                  key={item.id}
                >
                  <td className="p-3">
                    {item.name ||
                      item.details ||
                      "Item"}
                  </td>

                  <td className="p-3 text-sm text-slate-500">
                    {item.type ||
                      item.itemType ||
                      ""}
                  </td>

                  <td className="p-3 text-sm">
                    {kind === "trash" ? (
                      <>
                        <button
                          className="mr-3 text-blue-600"
                          onClick={() =>
                            action(
                              item.type,
                              item.id,
                              "restore"
                            )
                          }
                        >
                          Restore
                        </button>

                        <button
                          className="text-red-600"
                          onClick={() =>
                            action(
                              item.type,
                              item.id,
                              "delete"
                            )
                          }
                        >
                          Delete forever
                        </button>
                      </>
                    ) : (
                      <>
                        {item.type ===
                          "FILE" && (
                          <button
                            className="mr-3 text-blue-600"
                            onClick={async () => {
                              const response =
                                await request(
                                  "get",
                                  `/files/${item.id}/download`
                                );

                              window.open(
                                response.url,
                                "_blank",
                                "noopener,noreferrer"
                              );
                            }}
                          >
                            Download
                          </button>
                        )}

                        <button
                          className="text-blue-600"
                          onClick={() =>
                            action(
                              item.type,
                              item.id,
                              kind ===
                                "starred"
                                ? "unstar"
                                : "star"
                            )
                          }
                        >
                          {kind ===
                          "starred"
                            ? "Unstar"
                            : "Star"}
                        </button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          {!items.length && (
            <p className="p-10 text-center text-slate-500">
              Nothing here yet.
            </p>
          )}
        </div>
      )}
    </Layout>
  );
}

function ActivityTable({
  items,
}) {
  return (
    <div className="overflow-x-auto rounded-xl bg-white shadow">
      <table className="w-full text-left">
        <thead className="bg-slate-100">
          <tr>
            <th className="p-3">
              Action
            </th>

            <th className="p-3">
              Details
            </th>

            <th className="p-3">
              Time
            </th>
          </tr>
        </thead>

        <tbody>
          {items.map((item) => (
            <tr
              className="border-t"
              key={item.id}
            >
              <td className="p-3 font-medium">
                {item.action}
              </td>

              <td className="p-3">
                {item.details || "—"}
              </td>

              <td className="p-3 text-sm text-slate-500">
                {item.createdAt
                  ? new Date(
                      item.createdAt
                    ).toLocaleString()
                  : ""}
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      {!items.length && (
        <p className="p-10 text-center text-slate-500">
          No activity yet.
        </p>
      )}
    </div>
  );
}

function StoragePage({
  data,
}) {
  const plans = useQuery({
    queryKey: ["plans"],
    queryFn: () =>
      request("get", "/plans"),
  });

  const used =
    data?.usedBytes || 0;

  const quota =
    data?.quotaBytes || 1;

  const select = async (
    code
  ) => {
    await request(
      "post",
      `/plans/${code}/select`
    );

    location.reload();
  };

  return (
    <div className="space-y-5">
      <div className="rounded-xl bg-white p-6 shadow">
        <div className="flex justify-between">
          <b>
            {data?.plan || "Free"} plan
          </b>

          <span>
            {Math.round(
              used / 1048576
            )}{" "}
            MB /{" "}
            {Math.round(
              quota / 1048576
            )}{" "}
            MB
          </span>
        </div>

        <div className="mt-3 h-3 rounded-full bg-slate-200">
          <div
            className="h-3 rounded-full bg-blue-600"
            style={{
              width: `${Math.min(
                100,
                (used / quota) * 100
              )}%`,
            }}
          />
        </div>
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        {plans.data?.map((plan) => (
          <div
            className="rounded-xl bg-white p-5 shadow"
            key={plan.id}
          >
            <h3 className="font-bold">
              {plan.name}
            </h3>

            <p className="my-2 text-slate-500">
              {formatBytes(
                plan.quotaBytes
              )}
            </p>

            <button
              onClick={() =>
                select(plan.code)
              }
              className="rounded bg-blue-600 px-3 py-2 text-sm text-white"
            >
              Select plan
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}

function TagsPage() {
  const q = useQuery({
    queryKey: ["tags"],
    queryFn: () =>
      request("get", "/tags"),
  });

  const client = useQueryClient();

  const [name, setName] =
    useState("");

  const [color, setColor] =
    useState("#2563eb");

  const add = async (e) => {
    e.preventDefault();

    if (!name.trim()) return;

    await request("post", "/tags", {
      name: name.trim(),
      color,
    });

    setName("");
    q.refetch();
  };

  const edit = async (tag) => {
    const newName = prompt(
      "Tag name",
      tag.name
    );

    if (newName) {
      await request(
        "patch",
        `/tags/${tag.id}`,
        {
          name: newName,
          color: tag.color,
        }
      );

      q.refetch();
    }
  };

  const del = async (id) => {
    if (confirm("Delete tag?")) {
      await request(
        "delete",
        `/tags/${id}`
      );

      client.invalidateQueries({
        queryKey: ["tags"],
      });
    }
  };

  return (
    <Layout>
      <Header title="Tags & labels" />

      <form
        onSubmit={add}
        className="mb-5 flex flex-wrap gap-2 rounded-xl bg-white p-4 shadow"
      >
        <input
          required
          value={name}
          onChange={(e) =>
            setName(e.target.value)
          }
          placeholder="New label"
        />

        <input
          type="color"
          value={color}
          onChange={(e) =>
            setColor(e.target.value)
          }
        />

        <button className="rounded bg-blue-600 px-4 text-white">
          Create
        </button>
      </form>

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {q.data?.map((tag) => (
          <div
            className="flex items-center justify-between rounded-xl bg-white p-4 shadow"
            key={tag.id}
          >
            <span>
              <i
                className="mr-2 inline-block h-3 w-3 rounded-full"
                style={{
                  background:
                    tag.color,
                }}
              />{" "}
              {tag.name}
            </span>

            <span>
              <button
                className="mr-3 text-blue-600"
                onClick={() =>
                  edit(tag)
                }
              >
                Edit
              </button>

              <button
                className="text-red-600"
                onClick={() =>
                  del(tag.id)
                }
              >
                Delete
              </button>
            </span>
          </div>
        ))}
      </div>
    </Layout>
  );
}

function Pagination({
  page,
  setPage,
  more,
}) {
  return (
    <div className="flex gap-3">
      <button
        disabled={!page}
        onClick={() =>
          setPage(page - 1)
        }
        className="rounded border bg-white px-3 py-1 disabled:opacity-40"
      >
        Previous
      </button>

      <span className="py-1 text-sm text-slate-500">
        Page {page + 1}
      </span>

      <button
        disabled={!more}
        onClick={() =>
          setPage(page + 1)
        }
        className="rounded border bg-white px-3 py-1 disabled:opacity-40"
      >
        Next
      </button>
    </div>
  );
}

function PublicPage() {
  const token = location.pathname.split("/").pop();
  const [password, setPassword] = useState("");
  const [data, setData] = useState(null);
  const [contents, setContents] = useState(null);
  const [error, setError] = useState("");

  const browse = async (folderId) => {
    try {
      const result = await request("post", `/public/${token}/browse/${folderId}`, { password: password || null });
      setContents(result);
      setError("");
    } catch (e) {
      setError(e.response?.data?.message || "Unable to open folder");
    }
  };

  const access = async () => {
    try {
      const response = await request("post", `/public/${token}/access`, { password: password || null });
      setData(response);
      setError("");
      if (response.item?.type === "FOLDER") await browse(response.item.id);
      else setContents(null);
    } catch (e) {
      setError(e.response?.data?.message || "Access denied");
    }
  };

  const download = async (item) => {
    try {
      const endpoint = data?.item?.type === "FOLDER"
        ? `/public/${token}/files/${item.id}/download`
        : `/public/${token}/download`;
      const response = await request("post", endpoint, { password: password || null });
      window.open(response.url, "_blank", "noopener,noreferrer");
    } catch (e) {
      setError(e.response?.data?.message || "Download failed");
    }
  };

  return (
    <main className="min-h-screen bg-slate-50 p-6">
      <div className="mx-auto max-w-2xl rounded-2xl bg-white p-8 shadow">
        <h1 className="text-2xl font-bold">Shared CloudVault item</h1>
        <p className="mt-2 text-slate-500">Enter the link password if required.</p>
        <div className="mt-5 flex flex-wrap gap-2">
          <input className="min-w-0 flex-1" placeholder="Password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} />
          <button className="rounded bg-blue-600 px-4 py-2 text-white" onClick={access}>Open</button>
        </div>
        {error && <p className="mt-3 text-red-600">{error}</p>}
        {data && data.item?.type === "FILE" && (
          <div className="mt-5 rounded-lg bg-slate-50 p-4 flex items-center justify-between gap-3">
            <b className="break-all">{data.item.name}</b>
            <button className="text-blue-600" onClick={() => download(data.item)}>Download</button>
          </div>
        )}
        {contents && (
          <div className="mt-5 rounded-lg border bg-slate-50 p-4">
            <div className="mb-3 font-semibold">{contents.folder.name}</div>
            <div className="space-y-2">
              {contents.folders.map((folder) => (
                <button key={folder.id} className="block w-full rounded bg-white p-3 text-left hover:bg-blue-50" onClick={() => browse(folder.id)}>📁 {folder.name}</button>
              ))}
              {contents.files.map((file) => (
                <div key={file.id} className="flex items-center justify-between gap-3 rounded bg-white p-3">
                  <span className="min-w-0 break-all">📄 {file.name}</span>
                  <button className="shrink-0 text-blue-600" onClick={() => download(file)}>Download</button>
                </div>
              ))}
              {!contents.folders.length && !contents.files.length && <p className="text-sm text-slate-500">This folder is empty.</p>}
            </div>
          </div>
        )}
      </div>
    </main>
  );
}

function formatBytes(n = 0) {
  if (!n) return "0 B";

  const units = [
    "B",
    "KB",
    "MB",
    "GB",
    "TB",
  ];

  const index = Math.min(
    Math.floor(
      Math.log(n) /
        Math.log(1024)
    ),
    units.length - 1
  );

  return `${(
    n /
    1024 ** index
  ).toFixed(index ? 1 : 0)} ${
    units[index]
  }`;
}

function App() {
  return (
    <QueryClientProvider client={qc}>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route
              path="/login"
              element={<AuthPage />}
            />

            <Route
              path="/register"
              element={
                <AuthPage register />
              }
            />

            <Route
              path="/public/:token"
              element={<PublicPage />}
            />

            <Route
              path="/drive"
              element={
                <Protected>
                  <Drive />
                </Protected>
              }
            />

            {[
              "shared",
              "starred",
              "trash",
              "activity",
              "storage",
            ].map((kind) => (
              <Route
                key={kind}
                path={`/${kind}`}
                element={
                  <Protected>
                    <SimplePage
                      kind={kind}
                    />
                  </Protected>
                }
              />
            ))}

            <Route
              path="/tags"
              element={
                <Protected>
                  <TagsPage />
                </Protected>
              }
            />

            <Route
              path="*"
              element={
                <Navigate
                  to="/drive"
                  replace
                />
              }
            />
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

createRoot(
  document.getElementById("root")
).render(<App />);