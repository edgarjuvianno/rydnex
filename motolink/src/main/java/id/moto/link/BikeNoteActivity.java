package id.moto.link;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/// The note and photo for where the bike is parked. Opens in edit mode when empty, otherwise shows the full note.
public final class BikeNoteActivity extends LinkScreen
{
  private static final int PICK = 1;
  private static final int SHOT = 2;
  private static final int MAX_SIDE = 1280;

  private BikeStore mStore;
  private boolean mEditing;
  private String mDraft = "";
  private boolean mDeleting;
  private Uri mShotUri;

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    mStore = BikeStore.get(this);
    setScreenTitle(I18n.t("Parking note"));
    mEditing = !mStore.hasNote();
    mDraft = mStore.note();
    render();
  }

  private void render()
  {
    mBody.removeAllViews();
    LinearLayout c = card();
    if (mEditing)
    {
      EditText input = new EditText(this);
      input.setText(mDraft);
      input.setHint(I18n.t("Where exactly? Level, pillar, row…"));
      input.setTextColor(mText);
      input.setHintTextColor(mDim);
      input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                         | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
      input.setMinLines(3);
      LinkTheme.setTextSize(input, 16);
      input.setBackground(mTheme.recessedBg(this, 12));
      input.setPadding(dp(12), dp(10), dp(12), dp(10));
      c.addView(input);
      mBody.addView(c);
      if (mStore.hasPhoto())
        mBody.addView(photoView());
      LinearLayout photos = new LinearLayout(this);
      TextView shot = pill(I18n.t("Take photo"), false);
      shot.setOnClickListener(v -> {
        mDraft = input.getText().toString();
        takePhoto();
      });
      TextView pick = pill(I18n.t("Choose photo"), false);
      pick.setOnClickListener(v -> {
        mDraft = input.getText().toString();
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PICK);
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      lp.rightMargin = dp(12);
      photos.addView(shot, lp);
      photos.addView(pick, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
      phLp.bottomMargin = dp(12);
      mBody.addView(photos, phLp);
      TextView save = pill(I18n.t("Save"), true);
      save.setOnClickListener(v -> {
        mStore.saveNote(input.getText().toString().trim());
        mEditing = false;
        finish();
      });
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                    ViewGroup.LayoutParams.WRAP_CONTENT);
      slp.topMargin = 0;
      mBody.addView(save, slp);
      return;
    }
    if (mStore.hasPhoto())
      mBody.addView(photoView());
    if (!mStore.note().isEmpty())
    {
      c.addView(text(mStore.note(), 18, false, mText));
      c.addView(text(I18n.t("Saved ") + new SimpleDateFormat("EEE HH:mm", I18n.locale()).format(new Date(mStore.noteTime())),
                     13, false, mDim));
      mBody.addView(c);
    }
    LinearLayout row = new LinearLayout(this);
    TextView edit = pill(I18n.t("Edit"), false);
    edit.setOnClickListener(v -> {
      mEditing = true;
      mDraft = mStore.note();
      render();
    });
    TextView del = pill(mDeleting ? I18n.t("Tap again to delete") : I18n.t("Delete"), mDeleting);
    del.setOnClickListener(v -> {
      if (!mDeleting)
      {
        mDeleting = true;
        render();
        return;
      }
      mStore.clearNote();
      finish();
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(12);
    row.addView(edit, lp);
    row.addView(del, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mBody.addView(row);
  }

  private View photoView()
  {
    ImageView v = new ImageView(this);
    v.setAdjustViewBounds(true);
    v.setImageBitmap(BitmapFactory.decodeFile(mStore.photo().getPath()));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(12);
    v.setLayoutParams(lp);
    return v;
  }

  /// The camera app writes into a temporary gallery entry; it is copied to the phone's private storage and removed.
  private void takePhoto()
  {
    ContentValues v = new ContentValues();
    v.put(MediaStore.Images.Media.DISPLAY_NAME, "rydnex-parking.jpg");
    v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
    mShotUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
    if (mShotUri == null)
      return;
    try
    {
      startActivityForResult(new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, mShotUri),
                             SHOT);
    }
    catch (android.content.ActivityNotFoundException e)
    {
      getContentResolver().delete(mShotUri, null, null);
      mShotUri = null;
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data)
  {
    super.onActivityResult(requestCode, resultCode, data);
    ContentResolver cr = getContentResolver();
    Uri uri = requestCode == SHOT ? mShotUri : data == null ? null : data.getData();
    if (resultCode == RESULT_OK && uri != null)
      copyPhoto(uri);
    if (requestCode == SHOT && mShotUri != null)
    {
      cr.delete(mShotUri, null, null);
      mShotUri = null;
    }
    render();
  }

  private void copyPhoto(Uri uri)
  {
    try
    {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      try (InputStream in = getContentResolver().openInputStream(uri))
      {
        BitmapFactory.decodeStream(in, null, o);
      }
      o.inJustDecodeBounds = false;
      o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / MAX_SIDE);
      Bitmap b;
      try (InputStream in = getContentResolver().openInputStream(uri))
      {
        b = BitmapFactory.decodeStream(in, null, o);
      }
      if (b == null)
        return;
      File f = mStore.photo();
      f.getParentFile().mkdirs();
      try (FileOutputStream out = new FileOutputStream(f))
      {
        b.compress(Bitmap.CompressFormat.JPEG, 85, out);
      }
    }
    catch (IOException ignored)
    {
    }
  }
}
