.class public Lcom/example/guru/BaseActivity;
.super Landroidx/appcompat/app/AppCompatActivity;

# direct methods
.method public constructor <init>()V
    .locals 0
    invoke-direct {p0}, Landroidx/appcompat/app/AppCompatActivity;-><init>()V
    return-void
.end method

# onCreate override
.method protected onCreate(Landroid/os/Bundle;)V
    .locals 2
    .param p1, "savedInstanceState"

    # call super.onCreate(savedInstanceState)
    invoke-super {p0, p1}, Landroidx/appcompat/app/AppCompatActivity;->onCreate(Landroid/os/Bundle;)V

    # if (BuildConfig.DEBUG) goto clear
    sget-boolean v0, Lcom/example/guru/BuildConfig;->DEBUG:Z
    if-nez v0, :clear_flags

    # if (BuildConfig.ALLOW_SCREENSHOTS) goto clear
    sget-boolean v0, Lcom/example/guru/BuildConfig;->ALLOW_SCREENSHOTS:Z
    if-eqz v0, :end

:clear_flags
    # Window w = getWindow();
    invoke-virtual {p0}, Lcom/example/guru/BaseActivity;->getWindow()Landroid/view/Window;
    move-result-object v0

    # const v1 = 0x2000  # WindowManager.LayoutParams.FLAG_SECURE (8192)
    const/16 v1, 0x2000

    # w.clearFlags(FLAG_SECURE);
    invoke-virtual {v0, v1}, Landroid/view/Window;->clearFlags(I)V

:end
    return-void
.end method
