using UnityEngine;
using UnityEngine.UI;

// Test-only UGUI marker. Requires a Poco SDK that exports this active Text node.
// Place it in a dedicated QA Canvas; do not attach it to a gameplay object.
public sealed class LxGameQAIdentity : MonoBehaviour
{
    [SerializeField] private Text identityText;
    private float nextRefresh;

    private void Awake()
    {
        if (!Debug.isDebugBuild) { enabled = false; return; }
        if (identityText == null) identityText = GetComponent<Text>();
        if (identityText == null) { enabled = false; return; }
        identityText.gameObject.name = "LxGameQAIdentity";
        identityText.raycastTarget = false;
        identityText.text = "unbound";
    }

    private void Update()
    {
        if (Time.unscaledTime < nextRefresh) return;
        nextRefresh = Time.unscaledTime + 0.25f;
#if UNITY_ANDROID && !UNITY_EDITOR
        try
        {
            using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
            using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
            using (var version = new AndroidJavaClass("android.os.Build$VERSION"))
            {
                int sdk = version.GetStatic<int>("SDK_INT");
                AndroidJavaObject display;
                if (sdk >= 30) display = activity.Call<AndroidJavaObject>("getDisplay");
                else
                {
                    using (var manager = activity.Call<AndroidJavaObject>("getWindowManager"))
                        display = manager.Call<AndroidJavaObject>("getDefaultDisplay");
                }
                using (display)
                {
                    if (display == null) { identityText.text = "unbound"; return; }
                    identityText.text = activity.Call<string>("getPackageName") + "|" +
                        display.Call<int>("getDisplayId") + "|" + activity.Call<int>("getTaskId");
                }
            }
        }
        catch (System.Exception) { identityText.text = "unbound"; }
#else
        identityText.text = "unbound";
#endif
    }
}
