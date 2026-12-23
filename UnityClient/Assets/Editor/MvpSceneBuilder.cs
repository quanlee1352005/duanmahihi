#if UNITY_EDITOR
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.SceneManagement;

public static class MvpSceneBuilder
{
    [MenuItem("Tools/DuanMaHiHi/Create MVP Game Scene")]
    public static void CreateScene()
    {
        var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
        var root = new GameObject("GameBootstrap");
        root.AddComponent<GameBootstrap>();
        root.AddComponent<GameDebugHUD>();

        const string folder = "Assets/Scenes";
        if (!AssetDatabase.IsValidFolder(folder))
            AssetDatabase.CreateFolder("Assets", "Scenes");

        EditorSceneManager.SaveScene(scene, folder + "/Game.unity");
        EditorBuildSettings.scenes = new[]
        {
            new EditorBuildSettingsScene(folder + "/Game.unity", true)
        };
        Selection.activeGameObject = root;
        Debug.Log("MVP Game scene created. Press Play to connect to the server.");
    }
}
#endif