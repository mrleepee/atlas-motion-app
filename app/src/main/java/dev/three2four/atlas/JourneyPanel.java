package dev.three2four.atlas;
import android.app.*; import android.text.*; import android.view.*; import android.widget.*; import java.text.DateFormat; import java.util.*;

/** The part of the screen under the map: gaps to explain, journeys in the shown period, and adding a flight by hand. */
final class JourneyPanel extends LinearLayout {
 interface Actions{void save(Journey j);void dismiss(Journeys.Gap g);void remove(Journey j);}
 private static final int MAX_OPEN=3,INK=0xffe6f4f1,SOFT=0xffa7bfbb,FLIGHT_COLOUR=0xffd9b3ff;
 private final Activity home; private final Actions actions; private Airports airports; private String shown="";

 JourneyPanel(Activity home,Actions actions){super(home);this.home=home;this.actions=actions;setOrientation(VERTICAL);}
 private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}

 /** Rebuilds only when something changed, so buttons don't move under a finger while recording. */
 void show(Journey.Summary s,Airports airports,long from){this.airports=airports;ArrayList<Journey> visible=new ArrayList<>();for(Journey j:s.journeys)if(j.arriveMs>=from)visible.add(j);
  StringBuilder sig=new StringBuilder(airports==null?"-":"+");for(Journeys.Gap g:s.open)sig.append('g').append(g.key());for(Journey j:visible)sig.append('j').append(j.row);
  if(sig.toString().equals(shown))return;shown=sig.toString();removeAllViews();
  int n=0;for(Journeys.Gap g:s.open){if(n++==MAX_OPEN)break;gapCard(g);}
  if(s.open.size()>MAX_OPEN)text(this,"And "+(s.open.size()-MAX_OPEN)+" older gaps to answer after these.",13,SOFT);
  if(!visible.isEmpty()){text(this,"Journeys",19,INK);for(Journey j:visible)journeyRow(j);}
  button(this,"Add a flight…",()->flightDialog(null,null,null)).setEnabled(airports!=null);}

 private TextView text(ViewGroup to,String s,int size,int colour){TextView v=new TextView(home);v.setText(s);v.setTextSize(size);v.setTextColor(colour);v.setPadding(0,dp(4),0,dp(4));to.addView(v);return v;}
 private Button button(ViewGroup to,String s,Runnable r){Button b=new Button(home);b.setAllCaps(false);b.setText(s);b.setOnClickListener(v->r.run());to.addView(b);return b;}
 private void share(Button b){b.setLayoutParams(new LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));}
 private static String when(long t){return DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(t));}
 static String distance(double m){return String.format(Locale.getDefault(),"%,d km (%,d miles)",Math.round(m/1000),Math.round(m/1609.344));}

 private void gapCard(Journeys.Gap g){LinearLayout card=new LinearLayout(home);card.setOrientation(VERTICAL);card.setPadding(dp(14),dp(10),dp(14),dp(8));card.setBackgroundColor(0xff24474b);
  LayoutParams lp=new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);lp.bottomMargin=dp(10);addView(card,lp);
  text(card,g.flight()?"Flight from "+g.from.label()+" to "+g.to.label()+"?":"How did you travel these "+distance(g.metres)+"?",17,INK);
  text(card,"No GPS between "+when(g.a.t)+" and "+when(g.b.t)+(g.flight()?", "+distance(g.metres)+" apart.":"."),13,SOFT);
  LinearLayout row=new LinearLayout(home);card.addView(row);
  if(g.flight()){share(button(row,"Yes, add flight",()->actions.save(Journey.flight(g.from,g.to,g.a.t,g.b.t,false,g.key()))));share(button(row,"Something else",()->modeDialog(g)));}
  else share(button(row,"Choose…",()->modeDialog(g)));
  share(button(row,"Ignore",()->actions.dismiss(g)));}

 private void modeDialog(Journeys.Gap g){String[] names={"I flew","I drove","I took a train","Something else"};String[] modes={Journey.FLIGHT,Journey.DRIVE,Journey.TRAIN,Journey.OTHER};
  secure(new AlertDialog.Builder(home).setTitle("How did you travel?").setItems(names,(d,i)->{
   if(i==0){if(airports==null)return;flightDialog(airports.near(g.a.lat,g.a.lon,150000),airports.near(g.b.lat,g.b.lon,150000),g);}
   else actions.save(Journey.ground(modes[i],g,place(g.a),place(g.b)));}).setNegativeButton("Cancel",null).create());}
 /** The nearest town on the overview map, or coordinates until that has loaded. */
 private static String place(Journeys.Point p){Basemap b=Basemap.get();String town=b==null?null:b.nearestTown(p.lat,p.lon);return town!=null?town:String.format(Locale.US,"%.2f, %.2f",p.lat,p.lon);}

 private void journeyRow(Journey j){LinearLayout row=new LinearLayout(home);row.setGravity(Gravity.CENTER_VERTICAL);addView(row);
  LinearLayout words=new LinearLayout(home);words.setOrientation(VERTICAL);row.addView(words,new LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
  text(words,j.title(),15,Journey.FLIGHT.equals(j.mode)?FLIGHT_COLOUR:INK).setPadding(0,dp(4),0,0);
  text(words,(j.dateOnly?DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(j.departMs)):"Between "+when(j.departMs)+" and "+when(j.arriveMs))+" • about "+distance(j.metres),13,SOFT).setPadding(0,0,0,dp(4));
  button(row,"Remove",()->secure(new AlertDialog.Builder(home).setTitle("Remove this journey?").setMessage(j.title()+(j.gap.isEmpty()?"":"\n\nAtlas will ask about this gap again.")).setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->actions.remove(j)).create()));}

 /** Picks two airports, and a date unless the flight explains a gap. */
 private void flightDialog(Airports.Airport a,Airports.Airport b,Journeys.Gap g){if(airports==null)return;
  LinearLayout box=new LinearLayout(home);box.setOrientation(VERTICAL);box.setPadding(dp(24),dp(8),dp(24),0);
  AirportField from=new AirportField("From: city, airport or code",a),to=new AirportField("To: city, airport or code",b);box.addView(from);box.addView(to);
  Calendar day=Calendar.getInstance();
  if(g==null){Button date=new Button(home);date.setAllCaps(false);Runnable label=()->date.setText("Date: "+DateFormat.getDateInstance(DateFormat.MEDIUM).format(day.getTime()));label.run();box.addView(date);
   date.setOnClickListener(v->{DatePickerDialog p=new DatePickerDialog(home,(x,y,m,d)->{day.set(y,m,d);label.run();},day.get(Calendar.YEAR),day.get(Calendar.MONTH),day.get(Calendar.DAY_OF_MONTH));p.getDatePicker().setMaxDate(System.currentTimeMillis());p.show();});}
  AlertDialog dialog=new AlertDialog.Builder(home).setTitle("Add a flight").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create();secure(dialog);
  // Set after showing, so a missing airport keeps the dialog open.
  dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   if(from.chosen==null){from.setError("Pick an airport from the list");from.requestFocus();return;}
   if(to.chosen==null||to.chosen==from.chosen){to.setError(to.chosen==null?"Pick an airport from the list":"Same as the first airport");to.requestFocus();return;}
   if(g!=null)actions.save(Journey.flight(from.chosen,to.chosen,g.a.t,g.b.t,false,g.key()));
   else{day.set(Calendar.HOUR_OF_DAY,12);day.set(Calendar.MINUTE,0);day.set(Calendar.SECOND,0);day.set(Calendar.MILLISECOND,0);long t=day.getTimeInMillis();actions.save(Journey.flight(from.chosen,to.chosen,t,t,true,""));}
   dialog.dismiss();});}

 /** Dialogs show places, so they are kept out of screenshots like the main screen. */
 private static void secure(AlertDialog d){d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();}

 private final class AirportField extends AutoCompleteTextView {
  Airports.Airport chosen;
  AirportField(String hint,Airports.Airport start){super(home);setHint(hint);setSingleLine(true);setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);setThreshold(2);setSelectAllOnFocus(true);
   setAdapter(new AirportAdapter());if(start!=null){setText(start.label(),false);chosen=start;}
   addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}
    public void afterTextChanged(Editable s){if(chosen!=null&&!chosen.label().contentEquals(s))chosen=null;}});
   setOnItemClickListener((p,v,i,id)->{chosen=(Airports.Airport)p.getItemAtPosition(i);setError(null);});}
  protected CharSequence convertSelectionToString(Object o){return ((Airports.Airport)o).label();}
 }
 private final class AirportAdapter extends ArrayAdapter<Airports.Airport> {
  private final Filter filter=new Filter(){
   protected FilterResults performFiltering(CharSequence s){FilterResults r=new FilterResults();List<Airports.Airport> hits=s==null?new ArrayList<>():airports.search(s.toString(),20);r.values=hits;r.count=hits.size();return r;}
   @SuppressWarnings("unchecked") protected void publishResults(CharSequence s,FilterResults r){clear();if(r.values!=null)addAll((List<Airports.Airport>)r.values);notifyDataSetChanged();}};
  AirportAdapter(){super(home,android.R.layout.simple_dropdown_item_1line,new ArrayList<>());}
  public Filter getFilter(){return filter;}
 }
}
